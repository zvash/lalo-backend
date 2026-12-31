package comms.chat;

import static comms.identity.spi.MembershipStatus.ACTIVE;
import static comms.identity.spi.OrganizationRole.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import comms.organizations.internal.membership.MembershipService;
import comms.shared.*;
import fixture.chat.*;
import fixture.db.OwnerJdbc;
import fixture.identity.AccessWebTest;
import fixture.organizations.MembershipRows;
import java.util.*;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

@org.springframework.test.context.TestPropertySource(properties = "comms.events.resubmission.cron=-")
@AccessWebTest
@Import(ChatEventRecorder.class)
abstract class SendFixture {
    static final JsonMapper JSON = new JsonMapper();

    @Autowired
    MembershipRows rows;

    @Autowired
    ChatEventRecorder events;

    @Autowired
    PostgreSQLContainer db;

    @LocalServerPort
    int port;

    JdbcClient owner;
    ChatRequests a, b, admin;
    WorkspaceId org;
    UUID dm;
    final UUID key = UUID.randomUUID();

    @BeforeEach
    void setup() {
        owner = new OwnerJdbc(db).client();
        a = new ChatRequests(port);
        b = new ChatRequests(port);
        admin = new ChatRequests(port);
        org = a.workspace;
        rows.put(org, admin.user, OWNER, ACTIVE);
        rows.put(org, a.user, MEMBER, ACTIVE);
        rows.put(org, b.user, MEMBER, ACTIVE);
        dm = open(b);
    }

    UUID open(ChatRequests peer) {
        var reply = a.direct(org, peer.user);
        assertThat(reply.getStatusCode().value()).isEqualTo(201);
        return UUID.fromString(JSON.readTree(reply.getBody()).get("id").asString());
    }

    UUID group() {
        var id = new ChatRows(db).group(org, b.user, false, false).value();
        owner.sql("update chat.conversation_member set role='CREATOR' where conversation_id=?")
                .param(id)
                .update();
        owner.sql("insert into chat.conversation_member(conversation_id,workspace_id,user_id) values(?,?,?)")
                .params(id, org.value(), a.user.value())
                .update();
        owner.sql("update chat.conversation set member_count=2 where id=?")
                .param(id)
                .update();
        return id;
    }

    ResponseEntity<String> send(UUID id, UUID client) {
        return a.send(org, id, Map.of("clientMessageId", client, "text", "Private message"));
    }

    JsonNode body(ResponseEntity<String> reply, int status) {
        assertThat(reply.getStatusCode().value()).as(reply.getBody()).isEqualTo(status);
        assertThat(reply.getHeaders().containsHeader("Idempotent-Replayed")).isFalse();
        assertThat(reply.getHeaders().getLocation()).isNull();
        return JSON.readTree(reply.getBody());
    }

    JsonNode problem(ResponseEntity<String> reply, int status, String code) {
        var result = (ObjectNode) body(reply, status);
        assertThat(result.path("code").asString()).isEqualTo(code);
        assertThat(reply.getBody() + reply.getHeaders()).doesNotContain("Private message", key.toString());
        result.remove("traceId");
        result.remove("instance");
        return result;
    }

    String snapshot(UUID id) {
        return owner.sql("""
            select jsonb_build_array(c,
                (select jsonb_agg(m order by user_id) from chat.conversation_member m where conversation_id=c.id),
                (select jsonb_agg(s order by seq) from chat.message s where conversation_id=c.id))::text
            from chat.conversation c where id=?
            """).param(id).query(String.class).single()
                + events.posted(id).size();
    }

    @Autowired
    TransactionTemplate tx;

    @Autowired
    MembershipService memberships;

    void exit(boolean sender, boolean remove) {
        var target = sender ? a.user : b.user;
        if (remove) memberships.remove(admin.user, new comms.shared.OrgId(org.value()), target);
        else memberships.leave(target, new comms.shared.OrgId(org.value()));
    }

    void awaitBlocked() {
        await().pollInSameThread()
                .until(() -> rows.jdbc().sql("""
            select exists(select from pg_stat_activity where pg_backend_pid()=any(pg_blocking_pids(pid)))
            """).query(Boolean.class).single());
    }

    UUID post(UUID conversation) {
        return UUID.fromString(body(send(conversation, key), 201).get("id").asString());
    }

    ResponseEntity<String> edit(UUID id, String text) {
        return a.edit(org, dm, id, Map.of("text", text));
    }

    void system(UUID id) {
        owner.sql(
                        "update chat.message set kind='SYSTEM',sender_id=null,client_msg_id=null,body=null,system_event='{}' where id=?")
                .param(id)
                .update();
    }

    void endParticipation(UUID id) {
        owner.sql(
                        "update chat.conversation_member set status='ENDED',ended_at=now(),end_reason='LEFT',ended_by=user_id where conversation_id=? and user_id=?")
                .params(id, a.user.value())
                .update();
    }

    ResponseEntity<String> delete(UUID id) {
        return a.deleteMessage(org, dm, id);
    }
}
