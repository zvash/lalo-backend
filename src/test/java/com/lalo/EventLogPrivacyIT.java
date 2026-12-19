package com.lalo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.lalo.identity.events.AccountEmailChanged;
import com.lalo.identity.events.AccountProvisioned;
import com.lalo.shared.UserId;
import fixture.FreshLogging;
import fixture.events.EventProbe;
import fixture.events.EventRows;
import fixture.events.SecretProbeEvent;
import fixture.events.SecretProbeListener;
import fixture.time.MutableClock;
import java.time.Clock;
import java.time.Duration;
import java.util.UUID;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.modulith.events.EventPublication.Status;
import org.springframework.modulith.events.config.StalenessProperties;
import org.springframework.modulith.events.core.EventPublicationRegistry;
import org.springframework.modulith.events.core.EventPublicationRepository;
import org.springframework.modulith.events.core.PublicationTargetIdentifier;
import org.springframework.modulith.events.core.TargetEventPublication;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.convention.TestBean;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.json.JsonMapper;

@ExtendWith(OutputCaptureExtension.class)
class EventLogPrivacyIT {
    @TestConfiguration(proxyBeanMethods = false)
    static class IsolatedPostgres extends PostgresTestConfiguration {
        @Bean
        @Override
        PostgreSQLContainer postgres() {
            return container();
        }
    }

    @Nested
    @TestPropertySource(properties = "logging.level.root=INFO")
    class Production extends PrivacyCheck {}

    @Nested
    @ActiveProfiles("local")
    @TestPropertySource(
            properties = {"spring.docker.compose.enabled=false", "logging.level.org.springframework.modulith=DEBUG"})
    class Local extends PrivacyCheck {}

    @ExtendWith(FreshLogging.class)
    @SpringBootTest(properties = "lalo.events.resubmission.lock-at-least-for=0s")
    @Import({IsolatedPostgres.class, EventProbe.class, EventRows.class, SecretProbeListener.class})
    @DirtiesContext
    abstract static class PrivacyCheck {
        @MockitoBean
        JwtDecoder jwtDecoder;

        @TestBean(name = "clock")
        Clock clock;

        static Clock clock() {
            return new MutableClock();
        }

        @Autowired
        EventProbe probe;

        @Autowired
        EventRows rows;

        @Autowired
        SecretProbeListener listener;

        @Autowired
        EventPublicationRepository repository;

        @Autowired
        EventPublicationRegistry registry;

        @Autowired
        StalenessProperties staleness;

        @Autowired
        EventResubmissionJob job;

        @Test
        void protectsEmailDuringMissingProfileFailureAndRetry(CapturedOutput output) {
            int start = output.getAll().length();
            var id = new UserId(UUID.randomUUID());
            var canary = "private-" + UUID.randomUUID();
            var names = new com.lalo.organizations.events.MemberNamesChanged(
                    new com.lalo.shared.OrgId(UUID.randomUUID()), id);
            assertThat(names.getClass().getRecordComponents())
                    .extracting(java.lang.reflect.RecordComponent::getName)
                    .containsExactly("orgId", "userId");
            probe.publish(names);
            var change = new AccountEmailChanged(id, canary + "@example.test", 1);
            probe.publish(change);
            await().until(() -> repository.countByStatus(Status.FAILED) == 1);
            await().until(() -> output.getAll().substring(start).contains("AccountEmailChangedListener.on"));

            probe.publish(new AccountProvisioned(id, id.value() + "@example.test", "Test User", null));
            ((MutableClock) clock).advance(Duration.ofMinutes(2));
            job.resubmitFailedPublications();
            await().until(() -> rows.count("organizations.apply-email-change") == 0);
            assertThat(output.getAll().substring(start)).doesNotContain(canary);
        }

        @Test
        void protectsEventAndExceptionDuringRecovery(CapturedOutput output) {
            boolean local = this instanceof Local;
            assertThat(LoggerFactory.getLogger("com.lalo").isDebugEnabled()).isEqualTo(local);
            assertThat(LoggerFactory.getLogger("org.springframework.modulith").isDebugEnabled())
                    .isEqualTo(local);
            assertThat(LoggerFactory.getLogger(
                                    "org.springframework.modulith.events.core.DefaultEventPublicationRegistry")
                            .isInfoEnabled())
                    .isFalse();
            int start = output.getAll().length();
            var failed = new SecretProbeEvent(UUID.randomUUID(), "private-body-" + UUID.randomUUID());
            var stale = new SecretProbeEvent(UUID.randomUUID(), "stale-body-" + UUID.randomUUID());
            assertThat(failed.toString()).doesNotContain(failed.body());
            probe.publish(failed);
            await().untilAsserted(() ->
                    assertThat(repository.countByStatus(Status.FAILED)).isOne());
            await().until(() -> output.getAll().substring(start).contains("SimpleAsyncUncaughtExceptionHandler"));

            // Simulate a crash after the publisher committed but before the listener started.
            repository.create(TargetEventPublication.of(
                    stale, PublicationTargetIdentifier.of(SecretProbeListener.ID), clock.instant()));
            ((MutableClock) clock).advance(Duration.ofMinutes(6));
            registry.markStalePublicationsFailed(staleness);
            assertThat(repository.countByStatus(Status.FAILED)).isEqualTo(2);
            job.resubmitFailedPublications();
            await().untilAsserted(
                            () -> assertThat(rows.count(SecretProbeListener.ID)).isZero());
            assertThat(listener.completed()).containsExactlyInAnyOrder(failed, stale);

            var logs = output.getAll().substring(start);
            assertThat(logs)
                    .doesNotContain(
                            failed.body(), stale.body(), SecretProbeListener.FAILURE, SecretProbeListener.CAUSE);
            assertThat(logs).containsOnlyOnce("at fixture.events.SecretProbeListener.on");
            var errors = logs.lines()
                    .filter(line -> line.contains(local ? " ERROR " : "\"level\":\"ERROR\""))
                    .toList();
            assertThat(errors).hasSize(1);
            var error = errors.getFirst();
            assertThat(error).contains("SimpleAsyncUncaughtExceptionHandler");
            var trace = local
                    ? logs.substring(logs.indexOf(error))
                    : new JsonMapper().readTree(error).get("stack_trace").asString();
            assertThat(trace).contains("java.lang.IllegalStateException", "at fixture.events.SecretProbeListener.on");
        }
    }
}
