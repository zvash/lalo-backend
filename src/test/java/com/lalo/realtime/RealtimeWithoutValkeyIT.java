package com.lalo.realtime;

import static org.assertj.core.api.Assertions.assertThat;

import com.lalo.IsolatedValkeyTestConfiguration;
import com.lalo.PostgresTestConfiguration;
import fixture.web.ProbeConfiguration;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.test.annotation.DirtiesContext;
import org.testcontainers.containers.GenericContainer;
import tools.jackson.databind.json.JsonMapper;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import({PostgresTestConfiguration.class, IsolatedValkeyTestConfiguration.class, ProbeConfiguration.class})
@DirtiesContext
class RealtimeWithoutValkeyIT {
    private static final JsonMapper JSON = JsonMapper.builder().build();

    @Test
    void ticketsRequireValkeyAndProfileStillWorks(
            @LocalServerPort int port, @Autowired @Qualifier("valkey") GenericContainer<?> valkey) {
        var client = ProbeConfiguration.client(port);
        var token = "test-" + UUID.randomUUID();
        valkey.stop();

        var response = client.post()
                .uri("/v1/realtime/tickets")
                .headers(headers -> headers.setBearerAuth(token))
                .retrieve()
                .toEntity(String.class);
        assertThat(response.getStatusCode().value()).isEqualTo(503);
        assertThat(response.getHeaders().getFirst(HttpHeaders.RETRY_AFTER)).isEqualTo("1");
        assertThat(response.getHeaders().getCacheControl()).isEqualTo("no-store");
        var problem = JSON.readTree(response.getBody());
        assertThat(problem.path("code").asString()).isEqualTo("REALTIME_UNAVAILABLE");
        assertThat(problem.has("instance")).isFalse();

        assertThat(client.get()
                        .uri("/v1/me")
                        .headers(headers -> headers.setBearerAuth(token))
                        .retrieve()
                        .toBodilessEntity()
                        .getStatusCode()
                        .value())
                .isEqualTo(200);
    }
}
