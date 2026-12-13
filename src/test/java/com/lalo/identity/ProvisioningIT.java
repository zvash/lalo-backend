package com.lalo.identity;

import static fixture.web.ProblemAssertions.assertProblem;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.lalo.identity.internal.store.IdentityLinkRepository;
import com.lalo.shared.UserId;
import fixture.db.LockWaits;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.stream.IntStream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.testcontainers.postgresql.PostgreSQLContainer;

@ExtendWith(OutputCaptureExtension.class)
class ProvisioningIT extends AccountHttpTestSupport {
    @Autowired
    PostgreSQLContainer postgres;

    @Test
    void firstRequestCreatesBothRowsAndSecondKeepsEdits() {
        var id = success(get(token()));
        assertThat(id.version()).isEqualTo(7);
        assertThat(jdbc.sql("""
                    select p.full_name,p.display_name,p.time_zone,p.locale
                    from org.user_profile p join iam.identity_link l using(user_id)
                    where user_id=? and l.subject=? and l.email=? and p.email=l.email
                    and l.email_version=0 and p.email_version=0 and l.last_seen_at=l.created_at
                    """).params(id, subject, email).query().singleRow().values())
                .containsExactly("Test User", "Test User", "UTC", "fa-IR");
        jdbc.sql("update org.user_profile set display_name='Edited' where user_id=?")
                .param(id)
                .update();
        assertThat(success(get(token()))).isEqualTo(id);
        assertThat(jdbc.sql("select display_name from org.user_profile where user_id=?")
                        .param(id)
                        .query(String.class)
                        .single())
                .isEqualTo("Edited");
        assertSingleAccount();
    }

    private void assertSingleAccount() {
        assertThat(links(subject)).isOne();
        assertThat(profiles()).isOne();
        assertThat(gate.count(email)).isOne();
    }

    @Test
    void waiterUsesCommittedLink() throws Exception {
        race(false);
        assertSingleAccount();
    }

    @Test
    void waiterProvisionsAfterRollback(CapturedOutput output) throws Exception {
        race(true);
        assertThat(links(subject)).isOne();
        assertThat(profiles()).isOne();
        assertThat(gate.count(email)).isEqualTo(2);
        assertThat(output.getAll()).containsOnlyOnce("Request failed").doesNotContain(email);
    }

    private void race(boolean rollback) throws Exception {
        var entered = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        gate.beforeNextCommit(() -> {
            assertThat(profiles()).isOne();
            entered.countDown();
            try {
                if (!release.await(15, TimeUnit.SECONDS)) throw new IllegalStateException("Gate timed out");
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException(e);
            }
            if (rollback) {
                // A different constraint failure must reach the normal 500 handler.
                jdbc.sql("insert into org.user_profile select * from org.user_profile where email=?")
                        .param(email)
                        .update();
            }
        });
        var jwt = token();
        try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
            var first = pool.submit(() -> get(jwt));
            assertThat(entered.await(10, TimeUnit.SECONDS)).isTrue();
            var second = pool.submit(() -> get(jwt));
            try {
                await().atMost(Duration.ofSeconds(8)).until(() -> LockWaits.count(postgres) == 1);
            } finally {
                release.countDown();
            }
            var winner = success(second.get(10, TimeUnit.SECONDS));
            var response = first.get(10, TimeUnit.SECONDS);
            if (rollback) {
                assertProblem(response, 500, """
                    {"type":"https://docs.lalo.example/errors/internal-error","title":"Something went wrong on our side.","status":500,"code":"INTERNAL_ERROR"}
                    """);
            } else assertThat(success(response)).isEqualTo(winner);
        }
    }

    @Test
    void burstOfFirstRequests() {
        burst(token());
        assertSingleAccount();
    }

    private UUID burst(String jwt) {
        var barrier = new CyclicBarrier(16);
        try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
            var responses = IntStream.range(0, 16)
                    .mapToObj(i -> pool.submit(() -> {
                        barrier.await(10, TimeUnit.SECONDS);
                        return success(get(jwt));
                    }))
                    .toList();
            var ids = responses.stream()
                    .map(future -> {
                        try {
                            return future.get(20, TimeUnit.SECONDS);
                        } catch (Exception e) {
                            throw new AssertionError(e);
                        }
                    })
                    .distinct()
                    .toList();
            assertThat(ids).hasSize(1);
            return ids.getFirst();
        }
    }

    @Test
    void conflictRollsBackAndCanBeRetriedAfterReconciliation(CapturedOutput output) {
        var owner = success(get(token()));
        var other = UUID.randomUUID().toString();
        var jwt = issuer.token(c -> c.subject(other).claim("email", email.toUpperCase(java.util.Locale.ROOT)));
        // The successful owner's summary may finish after the client receives its response.
        await().until(() -> output.getAll().contains("\"userId\":\"" + owner + "\""));
        int start = output.getAll().length();
        var conflict = get(jwt);
        assertProblem(conflict, 409, """
                    {"type":"https://docs.lalo.example/errors/profile-email-conflict","title":"We could not set up your profile. Contact support.","status":409,"code":"PROFILE_EMAIL_CONFLICT"}
                    """);
        await().until(() -> output.getAll().substring(start).contains("\"status\":409"));
        assertThat(output.getAll()).doesNotContain(subject, other, jwt);
        assertThat(output.getAll().substring(start)).doesNotContain("userId", owner.toString());
        assertThat(links(other)).isZero();
        assertThat(profiles()).isOne();
        jdbc.sql("update org.user_profile set email=? where user_id=?")
                .params("released-" + email, owner)
                .update();
        assertThat(success(get(jwt))).isNotEqualTo(owner);
        assertThat(links(other)).isOne();
    }

    @Test
    void sameAccountAcceptsCaseChangesButRejectsConflictingAddresses() {
        var id = success(get(token()));
        var same = issuer.token(c -> c.subject(subject).claim("email", email.toUpperCase(java.util.Locale.ROOT)));
        assertThat(success(get(same))).isEqualTo(id);
        var before = version(id);
        var conflicting = issuer.token(c -> c.subject(subject)
                .issueTime(java.util.Date.from(java.time.Instant.now().minusSeconds(10)))
                .claim("email", "changed-" + email));
        assertThat(get(conflicting).getStatusCode().value()).isEqualTo(401);
        assertThat(version(id)).isEqualTo(before);
        assertSingleAccount();
    }

    @Test
    void disabledAccountCannotBeTouched() {
        var id = success(get(token()));
        jdbc.sql("update iam.identity_link set status='DISABLED', last_seen_at='epoch' where user_id=?")
                .param(id)
                .update();
        assertProblem(get(token()), 401, """
                    {"type":"https://docs.lalo.example/errors/unauthenticated","title":"Sign in to continue.","status":401,"code":"UNAUTHENTICATED"}
                    """);
        assertThat(jdbc.sql("select last_seen_at='epoch' from iam.identity_link where user_id=?")
                        .param(id)
                        .query(Boolean.class)
                        .single())
                .isTrue();
        assertSingleAccount();
    }

    @Test
    void onlyTouchesDueAccounts() {
        var jwt = token();
        var id = success(get(jwt));
        jdbc.sql("update iam.identity_link set last_seen_at=now()-interval '59 minutes' where user_id=?")
                .param(id)
                .update();
        var before = version(id);
        success(get(jwt));
        assertThat(version(id)).isEqualTo(before);
        jdbc.sql("update iam.identity_link set last_seen_at=now()-interval '1 hour' where user_id=?")
                .param(id)
                .update();
        assertThat(burst(jwt)).isEqualTo(id);
        var after = version(id);
        assertThat(jdbc.sql("select last_seen_at > now()-interval '1 minute' from iam.identity_link where user_id=?")
                        .param(id)
                        .query(Boolean.class)
                        .single())
                .isTrue();
        success(get(jwt));
        assertThat(version(id)).isEqualTo(after);
        assertSingleAccount();
    }

    @Test
    void concurrentTouchesUpdateOneRow(@Autowired IdentityLinkRepository repository) throws Exception {
        var id = new UserId(success(get(token())));
        jdbc.sql("update iam.identity_link set last_seen_at='epoch' where user_id=?")
                .param(id.value())
                .update();
        try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
            var barrier = new CyclicBarrier(2);
            java.util.concurrent.Callable<Boolean> touch = () -> {
                barrier.await(10, TimeUnit.SECONDS);
                return repository.touch(id);
            };
            var first = pool.submit(touch);
            var second = pool.submit(touch);
            assertThat(java.util.List.of(first.get(10, TimeUnit.SECONDS), second.get(10, TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder(true, false);
        }
    }

    private String version(UUID id) {
        return jdbc.sql("select xmin::text from iam.identity_link where user_id=?")
                .param(id)
                .query(String.class)
                .single();
    }
}
