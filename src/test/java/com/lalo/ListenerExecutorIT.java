package com.lalo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import com.zaxxer.hikari.HikariDataSource;
import fixture.events.EventProbe;
import fixture.events.EventProbeConfiguration;
import fixture.events.EventRows;
import fixture.events.ProbeEvent;
import fixture.events.ProbeListener;
import fixture.time.MutableClock;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Clock;
import java.time.Duration;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.aop.support.AopUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.core.task.AsyncTaskExecutor;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.modulith.events.FailedEventPublications;
import org.springframework.modulith.events.ResubmissionOptions;
import org.springframework.modulith.events.config.StalenessProperties;
import org.springframework.modulith.events.core.EventPublicationRegistry;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.convention.TestBean;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

@SpringBootTest(properties = "lalo.events.resubmission.cron=-")
// Resubmission scans the entire registry, including other modules' failures.
@Import({IsolatedPostgresTestConfiguration.class, EventProbeConfiguration.class})
@org.springframework.test.annotation.DirtiesContext
class ListenerExecutorIT {
    private static final MutableClock CLOCK = new MutableClock();

    @TestBean(name = "clock")
    Clock clock;

    static Clock clock() {
        return CLOCK;
    }

    @MockitoBean
    JwtDecoder jwtDecoder;

    @Autowired
    EventProbe probe;

    @Autowired
    ProbeListener listener;

    @Autowired
    EventRows rows;

    @Autowired
    HikariDataSource pool;

    @Autowired
    MeterRegistry meters;

    @Autowired
    FailedEventPublications failed;

    @Autowired
    EventPublicationRegistry registry;

    @Autowired
    StalenessProperties staleness;

    @Autowired
    @Qualifier("listenerExecutor")
    ThreadPoolTaskExecutor executor;

    @Autowired
    @Qualifier("applicationTaskExecutor")
    AsyncTaskExecutor application;

    @BeforeEach
    void reset() {
        CLOCK.reset();
        rows.deleteFixtureRows();
        listener.reset();
    }

    @AfterEach
    void releaseWorkers() {
        listener.release();
        await().until(() -> executor.getQueueSize() == 0 && executor.getActiveCount() == 0);
    }

    @Test
    void connectionBudgetIncludesRolloutAndOperationalHeadroom(@Autowired JdbcClient jdbc) {
        int maximum = jdbc.sql("show max_connections").query(Integer.class).single();
        assertThat(maximum).isGreaterThanOrEqualTo(13 * pool.getMaximumPoolSize() + 22);
    }

    @Test
    void onlyTwoProxiedListenersRunEvenWithSpareConnections() throws Exception {
        int maximum = pool.getMaximumPoolSize();
        pool.setMaximumPoolSize(16);
        try {
            blockWorkers();
            var queued = ProbeEvent.failingTimes(0);
            probe.publish(queued);
            assertThat(executor.getQueueSize()).isOne();
            assertThat(listener.attempts(queued)).isZero();
            assertThat(application.submit(() -> "available").get(2, TimeUnit.SECONDS))
                    .isEqualTo("available");
            listener.release();
            await().until(() -> rows.count(ProbeListener.ID) == 0);
            assertThat(listener.effects()).contains(queued.id()).hasSize(3);
        } finally {
            pool.setMaximumPoolSize(maximum);
        }
    }

    @Test
    void fullQueueRejectsBothDeliveriesWithoutHoldingThePublisherConnectionAndRecovers() {
        assertThat(pool.getMaximumPoolSize()).isEqualTo(6);
        var retry = ProbeEvent.failingTimes(1);
        probe.publish(retry);
        awaitStatus(retry, "FAILED");
        CLOCK.advance(Duration.ofSeconds(61));
        blockWorkers();
        for (int i = 0; i < 500; i++) {
            executor.execute(() -> {});
        }
        assertThat(executor.getQueueSize()).isEqualTo(500);
        var rejected = meters.get("lalo.events.rejected").counter();
        double before = rejected.count();
        var initial = ProbeEvent.failingTimes(0);
        var options = ResubmissionOptions.defaults().withMinAge(Duration.ofMinutes(1));
        assertTimeoutPreemptively(Duration.ofSeconds(2), () -> {
            probe.publish(initial);
            failed.resubmit(options);
        });
        assertThat(rejected.count()).isEqualTo(before + 2);
        awaitStatus(initial, "PUBLISHED");
        awaitStatus(retry, "RESUBMITTED");
        assertThat(listener.attempts(initial)).isZero();
        assertThat(listener.attempts(retry)).isOne();
        assertThat(pool.getHikariPoolMXBean().getActiveConnections()).isEqualTo(2);

        releaseWorkers();
        CLOCK.advance(Duration.ofMinutes(6));
        registry.markStalePublicationsFailed(staleness);
        awaitStatus(initial, "FAILED");
        awaitStatus(retry, "FAILED");
        failed.resubmit(options);
        await().until(() -> rows.count(ProbeListener.ID) == 0);
        assertThat(listener.effects())
                .containsOnlyOnce(initial.id(), retry.id())
                .hasSize(4);
        assertThat(listener.attempts(initial)).isOne();
        assertThat(listener.attempts(retry)).isEqualTo(2);
    }

    private void blockWorkers() {
        assertThat(AopUtils.isAopProxy(listener)).isTrue();
        listener.holdNextSuccess();
        var first = ProbeEvent.failingTimes(0);
        var second = ProbeEvent.failingTimes(0);
        probe.publish(first);
        probe.publish(second);
        await().until(() -> listener.attempts(first) == 1 && listener.attempts(second) == 1);
        assertThat(executor.getActiveCount()).isEqualTo(2);
    }

    private void awaitStatus(ProbeEvent event, String status) {
        await().untilAsserted(() ->
                assertThat(rows.find(event)).map(EventRows.Row::status).contains(status));
    }
}
