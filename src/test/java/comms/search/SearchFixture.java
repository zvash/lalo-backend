package comms.search;

import static comms.identity.spi.MembershipStatus.ACTIVE;
import static comms.identity.spi.OrganizationRole.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import comms.organizations.MemberDirectory;
import comms.search.internal.index.*;
import comms.search.internal.rebuild.IndexLifecycle;
import comms.shared.*;
import fixture.chat.ChatRequests;
import fixture.db.OwnerJdbc;
import fixture.events.EventProbe;
import fixture.organizations.MembershipRows;
import fixture.search.*;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Duration;
import java.util.*;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@SearchIndexTest
abstract class SearchFixture {
    static final JsonMapper JSON = new JsonMapper();
    static final Duration VISIBLE = Duration.ofSeconds(5);
    static final String MESSAGES = IndexKind.MESSAGES.alias();
    static final String MEMBERS = IndexKind.MEMBERS.alias();

    @Autowired
    SearchEngine engine;

    @Autowired
    MembershipRows rows;

    @Autowired
    EventProbe probe;

    @Autowired
    IndexLifecycle lifecycle;

    @Autowired
    MemberDirectory directory;

    @Autowired
    MeterRegistry meters;

    @Autowired
    PostgreSQLContainer db;

    @LocalServerPort
    int port;

    JdbcClient owner;
    ChatRequests a, b;
    WorkspaceId org;
    UUID dm;

    @BeforeEach
    void setup() {
        owner = new OwnerJdbc(db).client();
        a = new ChatRequests(port);
        b = new ChatRequests(port);
        org = a.workspace;
        rows.put(org, a.user, OWNER, ACTIVE);
        rows.put(org, b.user, MEMBER, ACTIVE);
        dm = UUID.fromString(body(a.direct(org, b.user), 201).get("id").asString());
    }

    JsonNode body(ResponseEntity<String> reply, int status) {
        assertThat(reply.getStatusCode().value()).as(reply.getBody()).isEqualTo(status);
        return JSON.readTree(reply.getBody());
    }

    UUID send(String text) {
        var reply = a.send(org, dm, Map.of("clientMessageId", UUID.randomUUID(), "text", text));
        return UUID.fromString(body(reply, 201).get("id").asString());
    }

    void awaitFound(UUID message) {
        await().atMost(VISIBLE).pollInterval(Duration.ofMillis(100)).until(() -> engine.finds(MESSAGES, org, message));
    }

    /** Wait until this module handled every event. Rows of other modules do not matter here. */
    void awaitIndexed() {
        await().atMost(Duration.ofSeconds(15))
                .until(() ->
                        owner.sql("select count(*) from modulith.event_publication where listener_id like 'search.%'")
                                        .query(Long.class)
                                        .single()
                                == 0);
    }

    IndexState state(IndexKind kind) {
        return lifecycle.all().stream()
                .filter(state -> state.kind() == kind)
                .findFirst()
                .orElseThrow();
    }

    String index(IndexKind kind) {
        return kind.index(state(kind).currentVersion());
    }

    /** Message ID to version, as PostgreSQL holds them. */
    Map<String, Integer> storedMessages(WorkspaceId organization) {
        var stored = new HashMap<String, Integer>();
        owner.sql("select id, version from chat.message where workspace_id=? and kind='USER' and deleted_at is null")
                .param(organization.value())
                .query(rs -> {
                    stored.put(rs.getString(1), rs.getInt(2));
                });
        return stored;
    }

    Map<String, Integer> indexedMessages(String index, WorkspaceId organization) {
        engine.refresh(index);
        var indexed = new HashMap<String, Integer>();
        for (var hit : engine.all(index, organization))
            indexed.put(hit.get("_id").asString(), hit.at("/_source/version").asInt());
        return indexed;
    }

    void assertMessagesMatch(String index, WorkspaceId organization) {
        assertThat(indexedMessages(index, organization)).isEqualTo(storedMessages(organization));
    }
}
