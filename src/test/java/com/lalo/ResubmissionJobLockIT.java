package com.lalo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.reset;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Test;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.modulith.events.FailedEventPublications;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;
import org.testcontainers.postgresql.PostgreSQLContainer;

class ResubmissionJobLockIT {
    private static final PostgreSQLContainer POSTGRES = PostgresTestConfiguration.container();
    private static ConfigurableApplicationContext a;
    private static ConfigurableApplicationContext b;

    private final List<String> runs = new CopyOnWriteArrayList<>();
    private final CountDownLatch entered = new CountDownLatch(1);
    private final CountDownLatch release = new CountDownLatch(1);

    @TestConfiguration(proxyBeanMethods = false)
    static class InstanceTestConfiguration {
        @Bean
        JwtDecoder jwtDecoder() {
            return token -> {
                throw new JwtException("Invalid token");
            };
        }

        @Bean
        @Primary
        FailedEventPublications recordingPublications() {
            return mock(FailedEventPublications.class);
        }
    }

    @BeforeAll
    static void start() {
        POSTGRES.start();
        a = startInstance("a");
        b = startInstance("b");
    }

    private static ConfigurableApplicationContext startInstance(String name) {
        var args = new ArrayList<String>();
        PostgresTestConfiguration.properties(POSTGRES)
                .forEach((key, value) -> args.add("--" + key + "=" + value.get()));
        args.addAll(List.of(
                "--spring.application.name=" + name,
                "--server.port=0",
                "--lalo.events.resubmission.lock-at-least-for=0s"));
        return new SpringApplicationBuilder(LaloApplication.class, InstanceTestConfiguration.class)
                .run(args.toArray(String[]::new));
    }

    @AfterAll
    static void stop() {
        try (POSTGRES;
                var first = a;
                var second = b) {
            // Close both contexts before stopping their shared database.
        }
    }

    @BeforeEach
    void holdDispatchUntilReleased() {
        for (var context : List.of(a, b)) {
            var failed = context.getBean(FailedEventPublications.class);
            reset(failed);
            doAnswer(call -> {
                        runs.add(context.getEnvironment().getRequiredProperty("spring.application.name"));
                        entered.countDown();
                        assertThat(release.await(15, TimeUnit.SECONDS)).isTrue();
                        return null;
                    })
                    .when(failed)
                    .resubmit(any());
        }
    }

    @Test
    void secondInstanceSkipsWhileTheFirstHoldsTheLock() throws Exception {
        try (var workers = Executors.newVirtualThreadPerTaskExecutor()) {
            var first = workers.submit(job(a)::resubmitFailedPublications);
            try {
                assertThat(entered.await(5, TimeUnit.SECONDS)).isTrue();
                workers.submit(job(b)::resubmitFailedPublications).get(5, TimeUnit.SECONDS);
                assertThat(runs).containsExactly("a");
            } finally {
                release.countDown();
                first.get(5, TimeUnit.SECONDS);
            }
        }
        job(b).resubmitFailedPublications();
        assertThat(runs).containsExactly("a", "b");
        assertThat(a.getBean(JdbcClient.class)
                        .sql("select name from platform.shedlock")
                        .query(String.class)
                        .list())
                .containsExactly(EventResubmissionJob.LOCK_NAME);
    }

    @RepeatedTest(20)
    void startingTogetherStillRunsOneAtATime() throws Exception {
        var barrier = new CyclicBarrier(2);
        var returned = new CountDownLatch(1);
        try (var workers = Executors.newVirtualThreadPerTaskExecutor()) {
            var calls = List.of(a, b).stream()
                    .map(context -> workers.submit(() -> {
                        barrier.await(5, TimeUnit.SECONDS);
                        job(context).resubmitFailedPublications();
                        returned.countDown();
                        return null;
                    }))
                    .toList();
            try {
                assertThat(entered.await(5, TimeUnit.SECONDS)).isTrue();
                // One call must return while the winner is still inside resubmit.
                assertThat(returned.await(5, TimeUnit.SECONDS)).isTrue();
            } finally {
                release.countDown();
                for (var call : calls) call.get(5, TimeUnit.SECONDS);
            }
            assertThat(runs).hasSize(1);
        }
    }

    private static EventResubmissionJob job(ConfigurableApplicationContext context) {
        return context.getBean(EventResubmissionJob.class);
    }
}
