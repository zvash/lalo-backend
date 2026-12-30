package comms;

import static fixture.web.ProbeConfiguration.client;
import static org.assertj.core.api.Assertions.assertThat;

import fixture.events.ProbeEvent;
import fixture.time.MutableClock;
import java.time.Clock;
import java.util.UUID;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.modulith.events.core.EventPublicationRepository;
import org.springframework.modulith.events.core.PublicationTargetIdentifier;
import org.springframework.modulith.events.core.TargetEventPublication;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.bean.override.convention.TestBean;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.JsonNode;

class EventPublicationMetricsIT {
    @Nested
    @SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
    @Import(PostgresTestConfiguration.class)
    class DefaultExposure {
        @MockitoBean
        JwtDecoder jwtDecoder;

        @Test
        void metricsAreUnavailableByDefault(@LocalServerPort int port) {
            var response = client(port)
                    .get()
                    .uri("/actuator/metrics/comms.events.failed")
                    .retrieve()
                    .toBodilessEntity();
            assertThat(response.getStatusCode().value()).isEqualTo(404);
        }
    }

    @Nested
    @SpringBootTest(
            webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
            properties = {"management.endpoints.web.exposure.include=health,metrics", "comms.events.metrics.refresh=0s"
            })
    @DirtiesContext
    class Exposed {
        @TestConfiguration(proxyBeanMethods = false)
        static class IsolatedPostgres extends PostgresTestConfiguration {
            @Bean
            @Override
            PostgreSQLContainer postgres() {
                return container();
            }
        }

        @MockitoBean
        JwtDecoder jwtDecoder;

        @TestBean(name = "clock")
        Clock clock;

        static Clock clock() {
            return new MutableClock();
        }

        @LocalServerPort
        int port;

        @Autowired
        EventPublicationRepository repository;

        @Test
        void gaugesTrackOutstandingPublicationsAcrossRetries() {
            assertGauges(0, 0, 0);
            var oldest = publish(90);
            repository.markFailed(oldest);
            repository.markFailed(publish(30));
            publish(0);
            assertGauges(2, 1, 90);

            repository.markResubmitted(oldest, clock.instant());
            assertGauges(1, 2, 90);
        }

        private UUID publish(int ageSeconds) {
            return repository
                    .create(TargetEventPublication.of(
                            ProbeEvent.failingTimes(0),
                            PublicationTargetIdentifier.of("fixture.metrics.none"),
                            clock.instant().minusSeconds(ageSeconds)))
                    .getIdentifier();
        }

        private void assertGauges(int failed, int attempts, int ageSeconds) {
            assertThat(value(metric("comms.events.failed"))).isEqualTo(failed);
            assertThat(value(metric("comms.events.attempts.max"))).isEqualTo(attempts);
            var age = metric("comms.events.outstanding.age");
            double seconds =
                    switch (age.get("baseUnit").asString()) {
                        case "seconds" -> value(age);
                        case "milliseconds" -> value(age) / 1000;
                        default -> throw new AssertionError("Unexpected time unit in " + age);
                    };
            assertThat(seconds).isEqualTo(ageSeconds);
        }

        private JsonNode metric(String name) {
            var response = client(port)
                    .get()
                    .uri("/actuator/metrics/{name}", name)
                    .retrieve()
                    .toEntity(JsonNode.class);
            assertThat(response.getStatusCode().value()).isEqualTo(200);
            return response.getBody();
        }

        private double value(JsonNode metric) {
            return metric.get("measurements").get(0).get("value").asDouble();
        }
    }
}
