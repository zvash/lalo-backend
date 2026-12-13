package com.lalo.identity.internal.keycloak;

import static fixture.keycloak.DevKeycloak.*;
import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.lalo.PostgresTestConfiguration;
import com.lalo.identity.internal.store.*;
import com.lalo.identity.spi.*;
import com.lalo.shared.*;
import fixture.identity.TestMemberships;
import fixture.keycloak.DevKeycloak;
import fixture.web.ProbeConfiguration;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.*;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.support.*;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.json.JsonMapper;

@SpringBootTest(
        properties = "logging.level.com.lalo.identity.internal.keycloak=DEBUG",
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import(TestMemberships.class)
@DirtiesContext
@ExtendWith(OutputCaptureExtension.class)
@DisplayName("ID-13: import account events without sharing them with organizations")
class KeycloakEventImportIT {
    private static final PostgreSQLContainer DB = PostgresTestConfiguration.container();

    @DynamicPropertySource
    static void setup(DynamicPropertyRegistry registry) {
        CONTAINER.start();
        DB.start();
        PostgresTestConfiguration.properties(DB).forEach(registry::add);
        registry.add("spring.security.oauth2.resourceserver.jwt.issuer-uri", () -> baseUrl() + "/realms/lalo");
        registry.add(
                "spring.security.oauth2.resourceserver.jwt.jwk-set-uri",
                () -> baseUrl() + "/realms/lalo/protocol/openid-connect/certs");
        registry.add("lalo.identity.events-client.server-url", DevKeycloak::baseUrl);
        registry.add("lalo.identity.events-client.client-secret", DevKeycloak::eventsSecret);
    }

    @Autowired
    JdbcClient jdbc;

    @Autowired
    KeycloakEventImportJob job;

    @Autowired
    TestMemberships memberships;

    @org.springframework.test.context.bean.override.mockito.MockitoSpyBean
    KeycloakEventsClient real;

    @Autowired
    EventCursorRepository cursors;

    @Autowired
    SecurityAuditLogRepository audit;

    @Autowired
    IdentityLinkRepository links;

    @Autowired
    TransactionTemplate tx;

    @Autowired
    UuidV7 ids;

    @Autowired
    ImportMetrics metrics;

    @Autowired
    MeterRegistry meters;

    @Autowired
    JsonMapper json;

    @LocalServerPort
    int port;

    private static final String PASS = "Local-dev-pass-1";

    private String email() {
        return UUID.randomUUID() + "@example.test";
    }

    @BeforeEach
    void clearCheckpoints() {
        new fixture.db.OwnerJdbc(DB)
                .client()
                .sql("delete from iam.keycloak_event_cursor")
                .update();
    }

    @Test
    void leastPrivilegeAndRetention() throws Exception {
        var config = get("lalo/events/config");
        assertThat(config.get("eventsExpiration").asInt()).isEqualTo(604800);
        for (var key : List.of("eventsEnabled", "adminEventsEnabled"))
            assertThat(config.get(key).asBoolean()).isTrue();
        assertThat(config.get("adminEventsDetailsEnabled").asBoolean()).isFalse();
        assertThat(config.get("enabledEventTypes").values())
                .extracting(v -> v.asString())
                .containsExactlyInAnyOrder("LOGIN", "LOGIN_ERROR", "UPDATE_CREDENTIAL");
        var token = eventsToken();
        for (var path : List.of("events", "admin-events")) {
            assertThat(eventAccess(token, path, "GET")).isEqualTo(200);
            assertThat(eventAccess(token, path, "DELETE")).isEqualTo(403);
        }
        assertThat(eventAccess(token, "users", "GET")).isEqualTo(403);
        assertThat(eventAccess(token, "users", "POST")).isEqualTo(403);
        var claims = json.readTree(Base64.getUrlDecoder().decode(token.split("\\.")[1]));
        assertThat(claims.at("/resource_access/realm-management/roles").values())
                .extracting(v -> v.asString())
                .containsExactly("view-events");
        assertThat(jdbc.sql("""
select privilege from unnest(array['SELECT','INSERT','UPDATE','DELETE','TRUNCATE','REFERENCES','TRIGGER','MAINTAIN']) privilege
where has_table_privilege('lalo_app','iam.keycloak_event_cursor',privilege)
""").query(String.class).list()).containsExactly("SELECT", "INSERT", "UPDATE");
        for (var sql : List.of(
                "delete from iam.keycloak_event_cursor",
                "truncate iam.keycloak_event_cursor",
                "drop table iam.keycloak_event_cursor"))
            assertThatThrownBy(() -> jdbc.sql(sql).update())
                    .rootCause()
                    .isInstanceOfSatisfying(java.sql.SQLException.class, ex -> assertThat(ex.getSQLState())
                            .isEqualTo("42501"));
    }

    @Test
    void realEvents(CapturedOutput output) throws Exception {
        long start = System.currentTimeMillis() - 100;
        String email = email();
        String subject = createUser(email, 201);
        resetPassword(subject, PASS, 204);
        var bearer = passwordGrant(email, PASS, 200).get("access_token").asString();
        var api = ProbeConfiguration.client(port)
                .mutate()
                .defaultHeaders(h -> h.setBearerAuth(bearer))
                .build();
        var user = new UserId(
                UUID.fromString(json.readTree(api.get().uri("/v1/me").retrieve().body(String.class))
                        .get("userId")
                        .asString()));
        var unlinked = email();
        var unknown = email();
        var other = createUser(unlinked, 201);
        resetPassword(other, PASS, 204);
        passwordGrant(unlinked, PASS, 200);
        passwordGrant(unknown, "invalid", 400);
        job.run();
        assertThat(links.existingUser(baseUrl() + "/realms/lalo", other)).isEmpty();
        assertThat(count(user, "SIGN_IN", "actor_user_id")).isOne();
        changeOwnPassword(email, PASS, "Another-local-password-1");
        resetPassword(subject, "short", 400);
        resetPassword(subject, "New-local-password-1", 204);
        passwordGrant(email, "incorrect", 400);
        job.run();
        job.run();
        assertThat(count(user, "SIGN_IN_FAILED", "target_id")).isOne();
        assertThat(count(user, "SIGN_IN_FAILED", "actor_user_id")).isZero();
        assertThat(count(user, "PASSWORD_CHANGED", "actor_user_id")).isOne();
        assertThat(count(user, "PASSWORD_CHANGED", "target_id")).isEqualTo(3);
        assertThat(jdbc.sql(
                                "select count(*) from iam.security_audit_log where target_id=? and actor_user_id is null and details->>'by'='OPERATOR'")
                        .param(user.value())
                        .query(Integer.class)
                        .single())
                .isEqualTo(2);
        boolean anonymousFailure = false;
        boolean anonymousLogin = false;
        for (var stream : EventStream.values()) {
            var rows = real.read(stream, start, System.currentTimeMillis(), 100);
            assertThat(rows.size()).isPositive();
            long previous = 0;
            for (var row : rows) {
                long time = row.get("time").asLong();
                assertThat(time).isGreaterThanOrEqualTo(previous);
                previous = time;
                var id = row.get("id").asString();
                assertThat(real.read(stream, time, time, 100).values())
                        .anyMatch(r -> r.get("id").asString().equals(id));
                var key = "lalo:" + stream.source + ":" + id;
                var stored = jdbc.sql(
                                "select to_jsonb(a)::text from iam.security_audit_log a where source_event_id=? and occurred_at=?")
                        .params(key, Instant.ofEpochMilli(time).atOffset(ZoneOffset.UTC))
                        .query(String.class)
                        .list();
                if (stream == USER
                        && row.path("details").path("username").asString("").equals(unknown)) {
                    assertThat(row.hasNonNull("userId")).isFalse();
                    assertThat(stored).hasSize(1);
                    assertThat(json.readTree(stored.getFirst()).get("action").asString())
                            .isEqualTo("SIGN_IN_FAILED");
                    anonymousFailure = true;
                }
                if (stream == USER && row.path("userId").asString("").equals(other)) {
                    assertThat(stored).hasSize(1);
                    assertThat(json.readTree(stored.getFirst()).get("action").asString())
                            .isEqualTo("SIGN_IN");
                    anonymousLogin = true;
                }
                if (KeycloakEvent.parse(stream, row).isEmpty()) {
                    assertThat(stored).isEmpty();
                    continue;
                }
                assertThat(stored).hasSize(1);
                var value = stored.getFirst();
                assertThat(value)
                        .doesNotContain(
                                email, subject, other, unknown, unlinked, PASS, "sessionId", "ipAddress", "userAgent");
                var record = json.readTree(value);
                assertThat(record.get("org_id").isNull()).isTrue();
                if (row.path("userId").asString("").equals(other)
                        || row.path("details").path("username").asString("").equals(unknown)) {
                    assertThat(record.get("actor_user_id").isNull()).isTrue();
                    assertThat(record.get("target_id").isNull()).isTrue();
                }
            }
        }
        assertThat(anonymousFailure).isTrue();
        assertThat(anonymousLogin).isTrue();
        for (int i = 0; i < 2; i++) {
            var org = new OrgId(UUID.randomUUID());
            for (var role : List.of(OrganizationRole.ADMIN, OrganizationRole.OWNER)) {
                memberships.put(org, user, role, MembershipStatus.ACTIVE);
                var response = api.get()
                        .uri("/v1/orgs/{id}/audit-log", org.value())
                        .retrieve()
                        .toEntity(String.class);
                assertThat(response.getStatusCode().value()).isEqualTo(200);
                assertThat(json.readTree(response.getBody()).get("items").size())
                        .isZero();
            }
        }
        assertThat(jdbc.sql("select count(*) from platform.shedlock where name='keycloak-event-import'")
                        .query(Integer.class)
                        .single())
                .isOne();
        assertThat(output.getAll()).doesNotContain(email, unknown, unlinked, bearer, eventsSecret(), PASS, subject);
    }

    int count(UserId user, String action, String column) {
        return jdbc.sql("select count(*) from iam.security_audit_log where action=? and " + column + "=?")
                .params(action, user.value())
                .query(Integer.class)
                .single();
    }

    private KeycloakEventImporter importer(KeycloakEventsClient client) {
        return new KeycloakEventImporter(client, cursors, audit, links, tx, ids, baseUrl() + "/realms/lalo", metrics);
    }

    private static final EventStream USER = EventStream.USER;
    private static final EventStream ADMIN = EventStream.ADMIN;

    private int imported(String prefix) {
        return jdbc.sql("select count(*) from iam.security_audit_log where source_event_id like ?")
                .param("lalo:user-events:" + prefix + "%")
                .query(Integer.class)
                .single();
    }

    @Test
    void replayIncompleteWindowAcrossMonthAndReadAllTies() {
        var end = LocalDate.now(ZoneOffset.UTC)
                .withDayOfMonth(1)
                .atStartOfDay()
                .toInstant(ZoneOffset.UTC)
                .plusSeconds(5);
        var initial = end.minusSeconds(30);
        cursors.advance(USER.source, initial);
        String prefix = UUID.randomUUID().toString();
        long before = end.minusSeconds(6).toEpochMilli(),
                after = end.minusSeconds(4).toEpochMilli();
        var events = new ArrayList<tools.jackson.databind.JsonNode>();
        for (int i = 0; i < 220; i++)
            events.add(json.createObjectNode()
                    .put("time", i < 40 ? before : after)
                    .put("type", "LOGIN_ERROR")
                    .put("id", prefix + i));
        var client = mock(KeycloakEventsClient.class);
        var fail = new java.util.concurrent.atomic.AtomicBoolean(true);
        when(client.read(eq(USER), anyLong(), anyLong(), anyInt())).thenAnswer(call -> {
            assertThat(TransactionSynchronizationManager.isActualTransactionActive())
                    .isFalse();
            long from = call.getArgument(1), to = call.getArgument(2);
            int limit = call.getArgument(3);
            if (from == after && fail.getAndSet(false)) throw new IllegalStateException("outage");
            var page = json.createArrayNode();
            events.stream()
                    .filter(e -> e.get("time").asLong() >= from && e.get("time").asLong() <= to)
                    .limit(limit)
                    .forEach(page::add);
            return page;
        });
        assertThatThrownBy(() -> importer(client).scan(USER, end)).hasMessage("outage");
        assertThat(imported(prefix)).isEqualTo(40);
        assertThat(cursors.through(USER.source)).contains(initial);
        importer(client).scan(USER, end);
        assertThat(imported(prefix)).isEqualTo(220);
        assertThat(cursors.through(USER.source)).contains(end);
        events.add(json.createObjectNode()
                .put("time", after + 1)
                .put("type", "LOGIN")
                .put("id", prefix + "late"));
        importer(client).scan(USER, end.plusSeconds(60));
        importer(client).scan(USER, end.plusSeconds(60));
        assertThat(imported(prefix)).isEqualTo(221);
        cursors.advance(USER.source, end);
        assertThat(cursors.through(USER.source)).contains(end.plusSeconds(60));
        assertThat(jdbc.sql("select count(distinct tableoid) from iam.security_audit_log where source_event_id like ?")
                        .param("lalo:user-events:" + prefix + "%")
                        .query(Integer.class)
                        .single())
                .isEqualTo(2);
    }

    @Test
    void emptyWindowsLagAndExpiredHistory() {
        var end = Instant.ofEpochMilli(System.currentTimeMillis());
        var counter =
                meters.get("lalo.audit.import.gaps").tag("source", ADMIN.source).counter();
        var lag =
                meters.get("lalo.audit.import.lag").tag("source", ADMIN.source).timeGauge();
        var before = counter.count();
        assertThat(metrics.lag(ADMIN)).isNaN();
        cursors.advance(ADMIN.source, end.minus(Duration.ofDays(8)));
        assertThat(lag.value(java.util.concurrent.TimeUnit.SECONDS)).isGreaterThan(604800);
        var client = mock(KeycloakEventsClient.class);
        when(client.read(eq(ADMIN), anyLong(), anyLong(), anyInt())).thenReturn(json.createArrayNode());
        importer(client).scan(ADMIN, end);
        verify(client).read(eq(ADMIN), eq(end.minus(Duration.ofDays(7)).toEpochMilli()), anyLong(), eq(100));
        assertThat(counter.count()).isEqualTo(before + 1);
        assertThat(cursors.through(ADMIN.source)).contains(end);
        assertThat(metrics.lag(ADMIN)).isBetween(0.0, 30.0);
    }

    @Test
    void refusesUnknownCompleteness() {
        var end = Instant.ofEpochMilli(System.currentTimeMillis());
        var last = end.minusSeconds(3);
        cursors.advance(USER.source, last);
        var client = mock(KeycloakEventsClient.class);
        var rows = json.createArrayNode();
        rows.addObject().put("type", "LOGIN").put("time", end.toEpochMilli());
        when(client.read(eq(USER), anyLong(), anyLong(), anyInt())).thenReturn(rows);
        assertThatThrownBy(() -> importer(client).scan(USER, end)).isInstanceOf(IllegalStateException.class);
        assertThat(cursors.through(USER.source)).contains(last);
    }

    @Test
    void excludesOtherEvents() {
        for (var type : List.of("UPDATE_PASSWORD", "UPDATE_CREDENTIAL", "LOGIN", "LOGIN_ERROR")) {
            var event =
                    json.createObjectNode().put("id", "test").put("type", type).put("time", 1);
            event.putObject("details")
                    .put("credential_type", "otp")
                    .put("grant_type", type.startsWith("LOGIN") ? "client_credentials" : "password");
            assertThat(KeycloakEvent.parse(USER, event)).isEmpty();
        }
        var reset = json.createObjectNode()
                .put("id", "test")
                .put("time", 1)
                .put("operationType", "ACTION")
                .put("resourceType", "USER")
                .put("resourcePath", "users/subject/reset-password")
                .put("error", "invalid");
        assertThat(KeycloakEvent.parse(ADMIN, reset)).isEmpty();
    }

    @Test
    void failureDoesNotStopOtherStreamOrSignIn(CapturedOutput output) throws Exception {
        doThrow(new IllegalStateException("private-keycloak-failure"))
                .when(real)
                .read(eq(USER), anyLong(), anyLong(), anyInt());
        job.run();
        assertThat(cursors.through(ADMIN.source)).isPresent();
        assertThat(cursors.through(USER.source)).isEmpty();
        String account = email();
        var subject = createUser(account, 201);
        resetPassword(subject, PASS, 204);
        var bearer = passwordGrant(account, PASS, 200).get("access_token").asString();
        assertThat(ProbeConfiguration.client(port)
                        .get()
                        .uri("/v1/me")
                        .headers(h -> h.setBearerAuth(bearer))
                        .retrieve()
                        .toBodilessEntity()
                        .getStatusCode()
                        .value())
                .isEqualTo(200);
        doCallRealMethod().when(real).read(eq(USER), anyLong(), anyLong(), anyInt());
        job.run();
        assertThat(cursors.through(USER.source)).isPresent();
        assertThat(output.getAll())
                .contains("Keycloak scan failed for user-events")
                .doesNotContain("private-keycloak-failure", bearer, account);
    }
}
