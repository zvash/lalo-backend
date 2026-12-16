package com.lalo.realtime;

import static org.assertj.core.api.Assertions.assertThat;

import fixture.web.ProbeConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import tools.jackson.databind.json.JsonMapper;

class RealtimeWithoutValkeyIT extends OutageFixture {
    private static final JsonMapper JSON = JsonMapper.builder().build();

    @Test
    void ticketsRequireValkeyAndProfileStillWorks() {
        valkey.stop();
        send("first");
        failed(1);
        long start = System.nanoTime();
        for (int i = 0; i < 4; i++) send("retry window");
        failed(5);
        assertThat(System.nanoTime() - start)
                .isLessThan(java.time.Duration.ofSeconds(1).toNanos());
        var client = ProbeConfiguration.client(port);
        var token = sender.token;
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
