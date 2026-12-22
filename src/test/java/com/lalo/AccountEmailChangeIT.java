package com.lalo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.lalo.identity.events.AccountEmailChanged;
import com.lalo.organizations.events.UserProfileChanged;
import com.lalo.shared.UserId;
import fixture.db.LockWaits;
import fixture.events.EventProbe;
import fixture.events.EventRows;
import fixture.security.TestIssuer;
import fixture.security.TestIssuerConfiguration;
import fixture.security.WhoAmIController;
import fixture.time.MutableClock;
import fixture.web.ProbeConfiguration;
import io.micrometer.core.instrument.MeterRegistry;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Date;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.event.EventListener;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.bean.override.convention.TestBean;
import org.testcontainers.postgresql.PostgreSQLContainer;

@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
            "lalo.events.resubmission.cron=-",
            "lalo.events.resubmission.lock-at-least-for=0s",
            "lalo.events.metrics.refresh=0s"
        })
@Import({
    AccountEmailChangeIT.Database.class,
    TestIssuerConfiguration.class,
    WhoAmIController.class,
    EventRows.class,
    EventProbe.class
})
@DirtiesContext
class AccountEmailChangeIT {
    private static final String LISTENER = "organizations.apply-email-change";

    @TestConfiguration(proxyBeanMethods = false)
    static class Database extends PostgresTestConfiguration {
        final ConcurrentLinkedQueue<AccountEmailChanged> published = new ConcurrentLinkedQueue<>();

        @EventListener
        void record(AccountEmailChanged event) {
            published.add(event);
        }

        final ConcurrentLinkedQueue<UserProfileChanged> profiles = new ConcurrentLinkedQueue<>();

        @EventListener
        void record(UserProfileChanged event) {
            profiles.add(event);
        }

        @Bean
        @Override
        PostgreSQLContainer postgres() {
            return container();
        }
    }

    @Autowired
    Database database;

    @Autowired
    PostgreSQLContainer postgres;

    @Autowired
    TestIssuer issuer;

    @Autowired
    JdbcClient jdbc;

    @Autowired
    EventRows rows;

    @Autowired
    EventProbe probe;

    @Autowired
    EventResubmissionJob job;

    @Autowired
    MeterRegistry meters;

    @LocalServerPort
    int port;

    @TestBean(name = "clock")
    Clock clock;

    static Clock clock() {
        return new MutableClock();
    }

    final String subject = UUID.randomUUID().toString();
    final String a = subject + "@example.test";
    final String b = "new-" + a;
    Instant start;
    UserId id;

    @BeforeEach
    void provision() {
        ((MutableClock) clock).reset();
        start = clock.instant().minusSeconds(60);
        database.published.clear();
        database.profiles.clear();
        id = login(subject, a, 0);
    }

    @Test
    void verifiedChangeReachesProfileAndCompletes() {
        assertThat(login(subject, b, 1)).isEqualTo(id);
        assertLink(b, 1, 1);
        assertThat(database.published).containsExactly(new AccountEmailChanged(id, b, 1));
        awaitProfile(id, b, 1);
        assertThat(database.profiles).containsExactly(new UserProfileChanged(id, b, 1));
    }

    @Test
    void unverifiedChangeDoesNothing() {
        var jwt = issuer.token(c -> c.subject(subject)
                .claim("email", b)
                .claim("email_verified", false)
                .issueTime(Date.from(start.plusSeconds(1))));
        var before = linkRevision();
        assertThat(get(jwt).getStatusCode().value()).isEqualTo(403);
        assertThat(linkRevision()).isEqualTo(before);
        assertThat(database.published).isEmpty();
        awaitProfile(id, a, 0);
    }

    @Test
    void newerCaseOnlyTokenBlocksDelayedAndTiedChangesWithoutPublishing() {
        login(subject, a.toUpperCase(Locale.ROOT), 2);
        assertLink(a, 0, 2);
        var before = linkRevision();
        for (int time : new int[] {1, 2}) {
            assertThat(get(token(subject, b, time)).getStatusCode().value()).isEqualTo(401);
        }
        login(subject, a, 0);
        assertThat(linkRevision()).isEqualTo(before);
        assertThat(database.published).isEmpty();
        awaitProfile(id, a, 0);
    }

    @Test
    void returningToOriginalAddressRequiresANewerToken() {
        login(subject, b, 1);
        awaitProfile(id, b, 1);
        assertThat(get(token(subject, a, 0)).getStatusCode().value()).isEqualTo(401);
        login(subject, a, 2);
        assertLink(a, 2, 2);
        awaitProfile(id, a, 2);
    }

    @Test
    void repeatedDeliveryPreservesUpdateTime() {
        var event = new AccountEmailChanged(id, b, 1);
        probe.publish(event);
        awaitProfile(id, b, 1);
        var before = updatedAt();
        probe.publish(event);
        awaitProfile(id, b, 1);
        assertThat(updatedAt()).isEqualTo(before);
    }

    @Test
    void obsoleteDeliveryCannotOverwriteNewerAddress() {
        probe.publish(new AccountEmailChanged(id, b, 2));
        awaitProfile(id, b, 2);
        var before = updatedAt();
        probe.publish(new AccountEmailChanged(id, a, 1));
        awaitProfile(id, b, 2);
        assertThat(updatedAt()).isEqualTo(before);
        assertThat(database.profiles).containsExactly(new UserProfileChanged(id, b, 2));
    }

    @Test
    void concurrentDeliveriesBothComplete() throws Exception {
        var event = new AccountEmailChanged(id, b, 1);
        try (var lock = connection()) {
            lockRow(lock, "select user_id from org.user_profile where user_id=? for update");
            probe.publish(event);
            probe.publish(event);
            await().until(() -> LockWaits.count(postgres) == 2);
            assertThat(rows.count(LISTENER)).isEqualTo(2);
            lock.commit();
        }
        awaitProfile(id, b, 1);
        assertThat(failed()).isZero();
    }

    @Test
    void sameTokenPublishesOnce() throws Exception {
        var jwt = token(subject, b, 1);
        assertThat(race(jwt, jwt)).isEqualTo(200);
        assertThat(database.published).containsExactly(new AccountEmailChanged(id, b, 1));
        assertLink(b, 1, 1);
        awaitProfile(id, b, 1);
    }

    @Test
    void simultaneousDifferentTokensKeepNewest() throws Exception {
        String newest = "latest-" + a;
        int status = race(token(subject, b, 1), token(subject, newest, 2));
        assertThat(status).isIn(200, 401);
        int version = status == 200 ? 2 : 1;
        assertThat(database.published).hasSize(version);
        assertLink(newest, version, 2);
        awaitProfile(id, newest, version);
    }

    private int race(String first, String second) throws Exception {
        try (var pool = Executors.newVirtualThreadPerTaskExecutor();
                var lock = connection()) {
            lockRow(lock, "select user_id from iam.identity_link where user_id=? for update");
            var one = pool.submit(() -> get(first));
            var two = pool.submit(() -> get(second));
            await().until(() -> LockWaits.count(postgres) == 2);
            lock.commit();
            int status = one.get(10, TimeUnit.SECONDS).getStatusCode().value();
            assertThat(two.get(10, TimeUnit.SECONDS).getStatusCode().value()).isEqualTo(200);
            return status;
        }
    }

    private Connection connection() throws SQLException {
        return DriverManager.getConnection(postgres.getJdbcUrl(), postgres.getUsername(), postgres.getPassword());
    }

    private void lockRow(Connection connection, String sql) throws SQLException {
        connection.setAutoCommit(false);
        try (var statement = connection.prepareStatement(sql)) {
            statement.setObject(1, id.value());
            try (var result = statement.executeQuery()) {
                assertThat(result.next()).isTrue();
            }
        }
    }

    @Test
    void conflictRecoversAfterPreviousOwnerChangesAddress() {
        var other = UUID.randomUUID().toString();
        var owner = login(other, b, 0);
        login(subject, b, 1);
        await().until(() -> failed() == 1);
        assertLink(b, 1, 1);
        assertProfile(id, a, 0);
        login(other, "released-" + b, 1);
        await().untilAsserted(() -> assertProfile(owner, "released-" + b, 1));
        retry();
        awaitProfile(id, b, 1);
    }

    @Test
    void swapNeedsOperatorHelp() {
        var other = UUID.randomUUID().toString();
        var owner = login(other, b, 0);
        login(subject, b, 1);
        login(other, a, 1);
        await().until(() -> failed() == 2);
        retry();
        await().until(() -> jdbc.sql("""
            select count(*) from modulith.event_publication
            where listener_id=? and status='FAILED' and last_resubmission_date is not null
            """).param(LISTENER).query(Integer.class).single() == 2);
        assertProfile(id, a, 0);
        assertProfile(owner, b, 0);

        // TR-13: the operator arranges a temporary verified address for the first holder.
        login(subject, "temporary-" + a, 2);
        await().untilAsserted(() -> assertProfile(id, "temporary-" + a, 2));
        retry();
        awaitProfile(owner, a, 1);
        login(subject, b, 3);
        awaitProfile(id, b, 3);
    }

    private void retry() {
        ((MutableClock) clock).advance(Duration.ofMinutes(2));
        job.resubmitFailedPublications();
    }

    private double failed() {
        return meters.get("lalo.events.failed").gauge().value();
    }

    private String token(String sub, String address, int seconds) {
        return issuer.token(
                c -> c.subject(sub).claim("email", address).issueTime(Date.from(start.plusSeconds(seconds))));
    }

    private UserId login(String sub, String address, int seconds) {
        var response = get(token(sub, address, seconds));
        assertThat(response.getStatusCode().value()).as(response.getBody()).isEqualTo(200);
        return new UserId(UUID.fromString(response.getBody()));
    }

    private ResponseEntity<String> get(String jwt) {
        return ProbeConfiguration.client(port)
                .get()
                .uri("/v1/probe/whoami")
                .headers(h -> h.setBearerAuth(jwt))
                .retrieve()
                .toEntity(String.class);
    }

    private String linkRevision() {
        return jdbc.sql("select xmin::text from iam.identity_link where user_id=?")
                .param(id.value())
                .query(String.class)
                .single();
    }

    private String updatedAt() {
        return jdbc.sql("select updated_at::text from org.user_profile where user_id=?")
                .param(id.value())
                .query(String.class)
                .single();
    }

    private void assertLink(String address, long version, int seconds) {
        assertThat(jdbc.sql(
                                "select email::text,email_version,extract(epoch from email_token_iat)::bigint from iam.identity_link where user_id=?")
                        .param(id.value())
                        .query()
                        .singleRow()
                        .values())
                .containsExactly(address, version, start.plusSeconds(seconds).getEpochSecond());
    }

    private void awaitProfile(UserId user, String address, long version) {
        await().untilAsserted(() -> {
            assertThat(rows.count(LISTENER)).isZero();
            assertProfile(user, address, version);
        });
    }

    private void assertProfile(UserId user, String address, long version) {
        assertThat(jdbc.sql("select email::text,email_version from org.user_profile where user_id=?")
                        .param(user.value())
                        .query()
                        .singleRow()
                        .values())
                .containsExactly(address, version);
    }
}
