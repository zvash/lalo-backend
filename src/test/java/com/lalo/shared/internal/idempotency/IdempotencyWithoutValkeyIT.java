package com.lalo.shared.internal.idempotency;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.junit.jupiter.api.Assertions.assertTimeout;

import com.lalo.PostgresTestConfiguration;
import com.lalo.TestImages;
import fixture.web.ProbeConfiguration;
import fixture.web.ProbeGroups;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Duration;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.web.client.RestClient;
import org.testcontainers.containers.GenericContainer;

@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"spring.data.redis.host=127.0.0.1", "spring.data.redis.port=1"})
@Import({PostgresTestConfiguration.class, ProbeConfiguration.class})
@DirtiesContext
class IdempotencyWithoutValkeyIT {
    @Autowired
    ProbeGroups groups;

    @Autowired
    MeterRegistry meters;

    @Autowired
    LettuceConnectionFactory connections;

    @Test
    void skipsValkeyQuicklyAndResumesReplayAfterRecovery(@LocalServerPort int port) {
        var client = ProbeConfiguration.client(port);
        var key = UUID.randomUUID().toString();
        var counter = meters.get("lalo.idempotency.unavailable").counter();
        assertThat(create(client, "invalid").getStatusCode().value()).isEqualTo(400);
        assertThat(counter.count()).isZero();

        for (int attempt = 0; attempt < 2; attempt++) {
            var response = assertTimeout(Duration.ofSeconds(1), () -> create(client, key));
            assertThat(response.getStatusCode().value()).as(response.getBody()).isEqualTo(201);
            assertThat(response.getHeaders().containsHeader("Idempotent-Replayed"))
                    .isFalse();
        }
        assertThat(groups.calls()).isEqualTo(2);
        assertThat(counter.count()).isEqualTo(2);

        // Redirect only this context's client to a live server. Keep the same store and backoff state.
        try (var valkey = new GenericContainer<>(TestImages.VALKEY).withExposedPorts(6379)) {
            valkey.start();
            connections.stop();
            var config = connections.getStandaloneConfiguration();
            config.setHostName(valkey.getHost());
            config.setPort(valkey.getMappedPort(6379));
            connections.start();
            await().atMost(Duration.ofSeconds(5)).untilAsserted(() -> {
                var response = create(client, key);
                assertThat(response.getHeaders().getFirst("Idempotent-Replayed"))
                        .isEqualTo("true");
            });
            int calls = groups.calls();
            assertThat(create(client, key).getStatusCode().value()).isEqualTo(201);
            assertThat(groups.calls()).isEqualTo(calls);
            connections.stop();
        }
    }

    private static ResponseEntity<String> create(RestClient client, String key) {
        return client.post()
                .uri("/v1/probe/groups")
                .headers(headers -> headers.setBearerAuth("test-user"))
                .header("Idempotency-Key", key)
                .contentType(MediaType.APPLICATION_JSON)
                .body("""
                        {"name":"Release","memberIds":["0193a2c4-2222-7000-8000-0123456789ab"]}
                        """)
                .retrieve()
                .toEntity(String.class);
    }
}
