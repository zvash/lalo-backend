package comms.chat;

import static comms.identity.spi.MembershipStatus.*;
import static comms.identity.spi.OrganizationRole.*;
import static fixture.chat.ChatRequests.path;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import comms.chat.internal.conversation.DirectConversationService;
import comms.chat.internal.store.ConversationRepository;
import comms.chat.internal.store.WorkspaceScope;
import comms.shared.*;
import fixture.chat.*;
import fixture.db.OwnerJdbc;
import fixture.identity.AccessWebTest;
import fixture.organizations.MembershipRows;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

@AccessWebTest
@Import(ChatEventRecorder.class)
class DirectConversationIT {
    private static final JsonMapper JSON = JsonMapper.builder().build();

    @Autowired
    MembershipRows rows;

    @Autowired
    ChatEventRecorder events;

    @Autowired
    TransactionTemplate tx;

    @Autowired
    DirectConversationService service;

    @LocalServerPort
    int port;

    JdbcClient owner;
    ChatRequests a, b;
    WorkspaceId org;

    @BeforeEach
    void setup(@Autowired PostgreSQLContainer db) {
        owner = new OwnerJdbc(db).client();
        a = new ChatRequests(port);
        b = new ChatRequests(port);
        org = a.workspace;
        rows.put(org, new UserId(UUID.randomUUID()), OWNER, ACTIVE);
        rows.put(org, a.user, MEMBER, ACTIVE);
        rows.put(org, b.user, MEMBER, ACTIVE);
    }

    private JsonNode body(ResponseEntity<String> reply, int status) {
        assertThat(reply.getStatusCode().value()).as(reply.getBody()).isEqualTo(status);
        return JSON.readTree(reply.getBody());
    }

    private JsonNode problem(ResponseEntity<String> reply, int status, String code) {
        var result = (ObjectNode) body(reply, status);
        assertThat(result.path("code").asString()).isEqualTo(code);
        result.remove("traceId");
        result.remove("instance");
        return result;
    }

    private void stored(int count) {
        assertThat(owner.sql("select count(*) from chat.conversation where workspace_id=?")
                        .param(org.value())
                        .query(Integer.class)
                        .single())
                .isEqualTo(count);
        assertThat(owner.sql(
                                "select user_id from chat.conversation_member where workspace_id=? and role='MEMBER' and status='ACTIVE' and last_read_seq=0 and joined_seq=0")
                        .param(org.value())
                        .query(UUID.class)
                        .list())
                .containsExactlyInAnyOrderElementsOf(count == 0 ? List.of() : List.of(a.user.value(), b.user.value()));
        assertThat(events.count(org)).isEqualTo(count);
    }

    @Test
    void createRepeatAndReadFromBothSides() {
        var first = a.direct(org, b.user);
        var created = body(first, 201);
        var id = created.get("id").asString();
        var location = path(org) + id;
        assertThat(first.getHeaders().getFirst("Location")).isEqualTo(location);
        assertThat(created.propertyNames())
                .containsExactlyInAnyOrder(
                        "id",
                        "kind",
                        "createdAt",
                        "lastSeq",
                        "lastReadSeq",
                        "lastMessageAt",
                        "otherUserId",
                        "unreadCount",
                        "otherUser",
                        "name",
                        "memberCount",
                        "creatorId",
                        "lastMessage");
        assertThat(created.get("kind").asString()).isEqualTo("DIRECT");
        assertThat(created.get("otherUserId").asString())
                .isEqualTo(b.user.value().toString());
        assertThat(created.get("lastSeq").asLong()).isZero();
        assertThat(created.get("lastReadSeq").asLong()).isZero();
        assertThat(created.get("lastMessageAt").isNull()).isTrue();
        Instant.parse(created.get("createdAt").asString());
        assertThat(body(a.get(location), 200)).isEqualTo(created);
        var repeat = a.direct(org, b.user);
        assertThat(repeat.getHeaders().getLocation()).isNull();
        assertThat(body(repeat, 200)).isEqualTo(created);
        var reverse = body(b.direct(org, a.user), 200);
        assertThat(reverse.get("id")).isEqualTo(created.get("id"));
        assertThat(reverse.get("otherUserId").asString())
                .isEqualTo(a.user.value().toString());
        assertThat(body(b.get(location), 200)).isEqualTo(reverse);
        stored(1);
        owner.sql("update chat.conversation set last_seq=2,last_message_at=now() where workspace_id=?")
                .param(org.value())
                .update();
        owner.sql("update chat.conversation_member set last_read_seq=2 where workspace_id=? and user_id=?")
                .params(org.value(), a.user.value())
                .update();
        assertThat(body(a.get(location), 200).get("lastReadSeq").asLong()).isEqualTo(2);
        assertThat(body(b.get(location), 200).get("lastReadSeq").asLong()).isZero();
    }

    @Test
    void parallelOpens() throws Exception {
        try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
            var start = new CyclicBarrier(20);
            var replies = new ArrayList<Future<ResponseEntity<String>>>();
            for (int i = 0; i < 20; i++) {
                boolean forward = i % 2 == 0;
                replies.add(pool.submit(() -> {
                    start.await(10, TimeUnit.SECONDS);
                    return forward ? a.direct(org, b.user) : b.direct(org, a.user);
                }));
            }
            int created = 0;
            var ids = new HashSet<String>();
            for (var future : replies) {
                var reply = future.get(30, TimeUnit.SECONDS);
                boolean winner = reply.getStatusCode().value() == 201;
                if (winner) created++;
                ids.add(body(reply, winner ? 201 : 200).get("id").asString());
            }
            assertThat(created).isOne();
            assertThat(ids).hasSize(1);
            stored(1);
        }
    }

    @Test
    void inactiveAndForeignPeersLookUnknown() {
        var never = new UserId(UUID.randomUUID());
        rows.profile(never);
        var left = new UserId(UUID.randomUUID());
        rows.put(org, left, MEMBER, LEFT);
        var removed = new UserId(UUID.randomUUID());
        rows.put(org, removed, MEMBER, REMOVED);
        var foreign = new UserId(UUID.randomUUID());
        rows.put(b.workspace, foreign, MEMBER, ACTIVE);
        var unknown = a.direct(org, new UserId(UUID.randomUUID()));
        var reference = problem(unknown, 422, "NOT_ACTIVE_MEMBERS");
        assertThat(reference.propertyNames()).containsExactlyInAnyOrder("code", "status", "title", "type");
        for (var user : List.of(never, left, removed, foreign)) {
            var reply = a.direct(org, user);
            assertThat(reply.getHeaders().headerNames())
                    .isEqualTo(unknown.getHeaders().headerNames());
            assertThat(problem(reply, 422, "NOT_ACTIVE_MEMBERS")).isEqualTo(reference);
            assertThat(reply.getBody() + reply.getHeaders())
                    .doesNotContain(user.value().toString());
        }
        stored(0);
    }

    @Test
    void validation() {
        var self = violation(a.direct(org, a.user), "userId", "SELF");
        assertThat(self.path("message").asString()).isEqualTo("Choose another person.");
        violation(a.open(org, Map.of(), MediaType.APPLICATION_JSON), "userId", "NOT_NULL");
        violation(a.open(org, Map.of("userId", "bad"), MediaType.APPLICATION_JSON), "userId", "INVALID_FORMAT");
        violation(a.get(path(org) + "1-1-1-1-1"), "id", "INVALID_FORMAT");
        assertThat(a.open(org, "{}", MediaType.TEXT_PLAIN).getStatusCode().value())
                .isEqualTo(415);
        stored(0);
    }

    private JsonNode violation(ResponseEntity<String> reply, String field, String reason) {
        var error = problem(reply, 400, "VALIDATION_FAILED").at("/errors/0");
        assertThat(error.path("field").asString()).isEqualTo(field);
        assertThat(error.path("reason").asString()).isEqualTo(reason);
        return error;
    }

    @Test
    void hiddenFromOtherMembersAndOwners() {
        var id = body(a.direct(org, b.user), 201).get("id").asString();
        var outsider = new ChatRequests(port);
        for (var role : List.of(MEMBER, OWNER)) {
            rows.put(org, outsider.user, role, ACTIVE);
            var missing = problem(outsider.get(path(org) + UUID.randomUUID()), 404, "CONVERSATION_NOT_FOUND");
            assertThat(problem(outsider.get(path(org) + id), 404, "CONVERSATION_NOT_FOUND"))
                    .isEqualTo(missing);
        }
        rows.put(b.workspace, a.user, OWNER, ACTIVE);
        problem(a.get(path(b.workspace) + id), 404, "CONVERSATION_NOT_FOUND");
        rows.put(org, a.user, MEMBER, LEFT);
        problem(a.get(path(org) + id), 403, "NOT_A_MEMBER");
        problem(a.get(path(org) + "bad"), 403, "NOT_A_MEMBER");
    }

    @ParameterizedTest
    @CsvSource({"true,false,403", "false,false,422", "false,true,200"})
    void exitCommitsBeforeOpen(boolean caller, boolean existing, int status) throws Exception {
        var first = existing ? body(a.direct(org, b.user), 201) : null;
        try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
            var waiting = tx.execute(t -> {
                rows.jdbc()
                        .sql("select id from org.organization where id=? for no key update")
                        .param(org.value())
                        .query(UUID.class)
                        .single();
                rows.put(org, caller ? a.user : b.user, MEMBER, LEFT);
                var open = pool.submit(() -> a.direct(org, b.user));
                awaitWaiter();
                return open;
            });
            var reply = waiting.get(10, TimeUnit.SECONDS);
            if (existing) {
                var peer = (tools.jackson.databind.node.ObjectNode) first.get("otherUser");
                peer.put("status", "REMOVED");
                peer.putNull("username");
                assertThat(body(reply, 200)).isEqualTo(first);
                assertThat(body(a.get(path(org) + first.get("id").asString()), 200))
                        .isEqualTo(first);
            } else problem(reply, status, caller ? "NOT_A_MEMBER" : "NOT_ACTIVE_MEMBERS");
            stored(existing ? 1 : 0);
        }
    }

    @Test
    void waitingInsertWinsAfterRollback(
            @Autowired WorkspaceScope scope, @Autowired ConversationRepository conversations) throws Exception {
        var aborted = new ConversationId(UUID.randomUUID());
        try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
            var waiting = tx.execute(t -> {
                scope.enter(org);
                assertThat(conversations.insertDirect(org, aborted, a.user, b.user))
                        .isTrue();
                t.setRollbackOnly();
                var open = pool.submit(() -> b.direct(org, a.user));
                awaitWaiter();
                return open;
            });
            var created = body(waiting.get(10, TimeUnit.SECONDS), 201);
            assertThat(created.get("id").asString())
                    .isNotEqualTo(aborted.value().toString());
            stored(1);
        }
    }

    @Test
    void exitWaitsForOpenCommit() throws Exception {
        try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
            var waiting = tx.execute(t -> {
                assertThat(service.openDirect(org, a.user, b.user).created()).isTrue();
                var leave = pool.submit(() -> b.client
                        .post()
                        .uri("/v1/workspaces/" + org.value() + "/leave")
                        .headers(h -> h.setBearerAuth(b.token))
                        .retrieve()
                        .toBodilessEntity());
                awaitWaiter();
                return leave;
            });
            assertThat(waiting.get(10, TimeUnit.SECONDS).getStatusCode().value())
                    .isEqualTo(204);
            body(a.direct(org, b.user), 200);
            stored(1);
        }
    }

    private void awaitWaiter() {
        await().pollInSameThread().until(() -> rows.jdbc()
                .sql("select exists(select from pg_stat_activity where pg_backend_pid()=any(pg_blocking_pids(pid)))")
                .query(Boolean.class)
                .single());
    }
}
