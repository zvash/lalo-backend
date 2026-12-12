package com.lalo.shared.internal.ratelimit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.junit.jupiter.api.Assertions.assertTimeout;

import com.lalo.PostgresTestConfiguration;
import com.lalo.TestImages;
import fixture.web.ProbeConfiguration;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Duration;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.web.client.RestClient;
import org.testcontainers.containers.GenericContainer;

@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
            "spring.data.redis.host=127.0.0.1",
            "spring.data.redis.port=1",
            "lalo.rate-limits.fallback-retry=1s"
        })
@Import({PostgresTestConfiguration.class, ProbeConfiguration.class})
@ExtendWith(OutputCaptureExtension.class)
@DirtiesContext
class RateLimitWithoutValkeyIT {
    @Autowired
    LettuceConnectionFactory connections;

    @Autowired
    MeterRegistry meters;

    @Test
    void enforcesLocalLimitsAndRecoversFromRefusalAndTimeout(@LocalServerPort int port, CapturedOutput output)
            throws Exception {
        var client = ProbeConfiguration.client(port);
        var fallback = meters.get("lalo.ratelimit.fallback").counter();
        assertThat(fallback.count()).isZero();
        for (int i = 0; i < 3; i++) {
            assertThat(assertTimeout(Duration.ofSeconds(1), () -> status(client)))
                    .isEqualTo(200);
        }
        assertThat(status(client)).isEqualTo(429);
        assertThat(fallback.count()).isEqualTo(4);
        assertThat(output.getAll()).contains("WARN", "Using local rate limits.");

        // Even different users with different forwarding headers share the direct peer's allowance.
        for (int i = 0; i <= 30; i++) {
            var response = client.get()
                    .uri("/v1/probe/limited-ip")
                    .headers(headers -> headers.setBearerAuth("test-" + UUID.randomUUID()))
                    .header("X-Forwarded-For", "192.0.2." + i)
                    .header("Forwarded", "for=192.0.2." + i)
                    .retrieve()
                    .toBodilessEntity();
            assertThat(response.getStatusCode().value()).isEqualTo(i < 30 ? 200 : 429);
        }

        // Only this test's server is paused. The exhausted local bucket remains in place throughout.
        try (var valkey = new GenericContainer<>(TestImages.VALKEY).withExposedPorts(6379)) {
            valkey.start();
            connections.stop();
            var config = connections.getStandaloneConfiguration();
            config.setHostName(valkey.getHost());
            config.setPort(valkey.getMappedPort(6379));
            connections.start();
            await().atMost(Duration.ofSeconds(5)).until(() -> status(client) == 200);
            // The new client must resume the same shared bucket without going through fallback.
            double before = fallback.count();
            connections.stop();
            connections.start();
            assertThat(status(client)).isEqualTo(200);
            assertThat(fallback.count()).isEqualTo(before);

            assertThat(valkey.execInContainer("valkey-cli", "CLIENT", "PAUSE", "1200", "ALL")
                            .getStdout())
                    .contains("OK");
            assertThat(assertTimeout(Duration.ofSeconds(1), () -> status(client)))
                    .isEqualTo(429);
            assertThat(fallback.count()).isEqualTo(before + 1);
            await().atMost(Duration.ofSeconds(5)).until(() -> status(client) == 200);
            assertThat(status(client)).isEqualTo(429);
            connections.stop();
        }
    }

    private static int status(RestClient client) {
        return client.get()
                .uri("/v1/probe/limited")
                .headers(headers -> headers.setBearerAuth("test-user"))
                .retrieve()
                .toBodilessEntity()
                .getStatusCode()
                .value();
    }
}
