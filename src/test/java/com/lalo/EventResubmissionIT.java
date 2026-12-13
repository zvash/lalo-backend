package com.lalo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import fixture.events.DurableProbe;
import fixture.events.EventProbe;
import fixture.events.EventProbeConfiguration;
import fixture.events.EventRows;
import fixture.events.EventRows.Row;
import fixture.events.ProbeEvent;
import fixture.events.ProbeListener;
import fixture.time.MutableClock;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.modulith.events.EventPublication.Status;
import org.springframework.modulith.events.config.StalenessProperties;
import org.springframework.modulith.events.core.EventPublicationRegistry;
import org.springframework.modulith.events.core.EventPublicationRepository;
import org.springframework.modulith.events.core.PublicationTargetIdentifier;
import org.springframework.modulith.events.core.TargetEventPublication;
import org.springframework.scheduling.config.ScheduledTaskHolder;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.bean.override.convention.TestBean;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.testcontainers.postgresql.PostgreSQLContainer;

@SpringBootTest(properties = "lalo.events.resubmission.lock-at-least-for=0s")
@Import({EventResubmissionIT.IsolatedPostgres.class, DurableProbe.class, EventProbeConfiguration.class})
@DirtiesContext
class EventResubmissionIT {
    @TestConfiguration(proxyBeanMethods = false)
    static class IsolatedPostgres extends PostgresTestConfiguration {
        @Bean
        @Override
        PostgreSQLContainer postgres() {
            return container().withInitScript("fixture/effects.sql");
        }
    }

    @AfterEach
    void releaseListener() {
        listener.release();
    }

    static final MutableClock CLOCK = new MutableClock();

    @TestBean(name = "clock")
    Clock clock;

    static Clock clock() {
        return CLOCK;
    }

    @MockitoBean
    JwtDecoder jwtDecoder;

    @Autowired
    EventResubmissionJob job;

    @Autowired
    EventProbe probe;

    @Autowired
    ProbeListener listener;

    @Autowired
    EventRows rows;

    @Autowired
    EventPublicationRepository repository;

    @Autowired
    EventPublicationRegistry registry;

    @Autowired
    StalenessProperties staleness;

    @BeforeEach
    void reset() {
        CLOCK.reset();
        rows.deleteFixtureRows();
        listener.reset();
    }

    @Test
    void testContextsDisableAutomaticRetries(@Autowired ScheduledTaskHolder tasks) {
        assertThat(tasks.getScheduledTasks())
                .noneMatch(task -> task.getTask().toString().equals(ResubmissionScheduleIT.RETRY_METHOD));
    }

    @Test
    @DisplayName("TR-03: a listener fails once, the job resubmits the publication, it completes and its row is deleted")
    void failedPublicationIsResubmittedCompletedAndDeleted() {
        var event = ProbeEvent.failingTimes(1);
        probe.publish(event);
        await().untilAsserted(() -> assertThat(rows.find(event))
                .hasValueSatisfying(row ->
                        assertThat(row).extracting(Row::status, Row::attempts).containsExactly("FAILED", 1)));

        listener.holdNextSuccess(); // keep the second delivery open so the test can see it
        CLOCK.advance(Duration.ofSeconds(61)); // older than the minimum age of 1 minute
        job.resubmitFailedPublications();

        await().untilAsserted(() -> assertThat(rows.find(event)).hasValueSatisfying(row -> {
            assertThat(row.status()).isIn("RESUBMITTED", "PROCESSING");
            assertThat(row.attempts()).isEqualTo(2);
            assertThat(row.lastResubmission()).isAfter(row.published());
        }));
        listener.release();

        await().untilAsserted(() -> assertThat(rows.find(event)).isEmpty()); // completion-mode delete
        assertThat(listener.attempts(event)).isEqualTo(2);
        assertThat(listener.effects()).containsExactly(event.id());
    }

    @Test
    @DisplayName("TRD 6.5: the job leaves failed publications at or below 1 minute alone")
    void respectsTheMinimumAge() {
        var event = ProbeEvent.failingTimes(1);
        probe.publish(event);
        await().untilAsserted(
                        () -> assertThat(rows.find(event)).map(Row::status).contains("FAILED"));
        CLOCK.advance(Duration.ofSeconds(59));
        job.resubmitFailedPublications();
        assertThat(rows.find(event)).map(Row::attempts).contains(1);
        CLOCK.advance(Duration.ofSeconds(1)); // exact cutoff, fixed at database precision
        job.resubmitFailedPublications(); // selects nothing, so nothing runs asynchronously
        assertThat(rows.find(event)).map(Row::attempts).contains(1);
        assertThat(listener.attempts(event)).isEqualTo(1);
    }

    @ParameterizedTest
    @EnumSource(
            value = Status.class,
            names = {"PUBLISHED", "PROCESSING", "RESUBMITTED"})
    void recoversStalePublications(Status status) {
        var event = ProbeEvent.failingTimes(0);
        var lastDelivery = CLOCK.instant().minusSeconds(299);
        var published = status == Status.RESUBMITTED ? lastDelivery.minusSeconds(120) : lastDelivery;
        var id = create(event, published);
        if (status == Status.PROCESSING) repository.markProcessing(id);
        if (status == Status.RESUBMITTED) repository.markResubmitted(id, lastDelivery);

        registry.markStalePublicationsFailed(staleness);
        assertThat(rows.find(event)).map(Row::status).contains(status.name());
        CLOCK.advance(Duration.ofSeconds(2));
        registry.markStalePublicationsFailed(staleness);
        assertThat(rows.find(event)).map(Row::status).contains("FAILED");

        job.resubmitFailedPublications();
        await().untilAsserted(() -> assertThat(rows.find(event)).isEmpty());
        assertThat(listener.effects()).containsExactly(event.id());
    }

    @ParameterizedTest
    @CsvSource({"0, 500", "120, 380", "500, 0"})
    void resubmitsAtMostOneBatch(int inFlight, int expected) {
        var old = CLOCK.instant().minusSeconds(120);
        for (int i = 0; i < 500; i++) {
            repository.markFailed(create(ProbeEvent.failingTimes(0), old));
        }
        var newest = ProbeEvent.failingTimes(0);
        repository.markFailed(create(newest, old.plusSeconds(1)));
        for (int i = 0; i < inFlight; i++) {
            repository.markResubmitted(create(ProbeEvent.failingTimes(0), old), CLOCK.instant());
        }
        repository.markProcessing(create(ProbeEvent.failingTimes(0), old));

        // Keep both workers busy so dispatch must return before the selected listeners finish.
        listener.holdNextSuccess();
        try {
            job.resubmitFailedPublications();
            assertThat(repository.countByStatus(Status.FAILED)).isEqualTo(501 - expected);
        } finally {
            listener.release();
        }

        await().atMost(Duration.ofSeconds(60))
                .untilAsserted(() -> assertThat(rows.count(ProbeListener.ID)).isEqualTo(502 + inFlight - expected));
        assertThat(listener.effects()).hasSize(expected);
        assertThat(rows.find(newest))
                .hasValueSatisfying(row ->
                        assertThat(row).extracting(Row::status, Row::attempts).containsExactly("FAILED", 1));
    }

    private UUID create(ProbeEvent event, Instant published) {
        return repository
                .create(TargetEventPublication.of(event, PublicationTargetIdentifier.of(ProbeListener.ID), published))
                .getIdentifier();
    }

    @Test
    void duplicateRetriesCommitOnlyOneEffect(@Autowired JdbcClient jdbc, @Autowired DurableProbe durable) {
        var operation = UUID.randomUUID();
        for (int i = 0; i < 2; i++) {
            var publication = repository.create(TargetEventPublication.of(
                    new DurableProbe.Delivery(operation, i),
                    PublicationTargetIdentifier.of(DurableProbe.ID),
                    CLOCK.instant().minusSeconds(120)));
            repository.markFailed(publication.getIdentifier());
        }
        job.resubmitFailedPublications();
        await().untilAsserted(() -> assertThat(rows.count(DurableProbe.ID)).isZero());
        assertThat(durable.attempts()).isEqualTo(2);
        assertThat(jdbc.sql("select operation_id from public.fixture_effect")
                        .query(UUID.class)
                        .list())
                .containsExactly(operation);
    }
}
