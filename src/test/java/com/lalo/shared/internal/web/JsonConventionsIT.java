package com.lalo.shared.internal.web;

import static org.assertj.core.api.Assertions.assertThat;

import fixture.web.ProbeConfiguration;
import fixture.web.ProbeWebTest;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.MediaType;
import tools.jackson.databind.JsonNode;

@ProbeWebTest
class JsonConventionsIT {
    @Test
    void acceptsNewFieldsAndWritesUuidAndUtcInstantAsStrings(@LocalServerPort int port) {
        var response = ProbeConfiguration.client(port)
                .post()
                .uri("/v1/probe/groups")
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .headers(headers -> headers.setBearerAuth("test-user"))
                .contentType(MediaType.APPLICATION_JSON)
                .body("""
                        {"name":"Café","memberIds":["0193a2c4-2222-7000-8000-0123456789ab"],"futureField":true}
                        """)
                .retrieve()
                .toEntity(JsonNode.class);

        assertThat(response.getStatusCode().value()).isEqualTo(201);
        var group = response.getBody();
        var id = UUID.fromString(group.get("id").asString());
        assertThat(response.getHeaders().getLocation()).hasToString("/v1/probe/groups/" + id);
        assertThat(group.get("name").asString()).isEqualTo("Café");
        assertThat(group.get("createdAt").asString()).isEqualTo("2026-12-08T09:30:00Z");
    }
}
