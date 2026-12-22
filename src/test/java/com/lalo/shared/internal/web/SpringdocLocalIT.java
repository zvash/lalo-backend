package com.lalo.shared.internal.web;

import static org.assertj.core.api.Assertions.assertThat;

import com.lalo.PostgresTestConfiguration;
import fixture.web.ProbeConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import tools.jackson.databind.JsonNode;

@ActiveProfiles("local")
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"spring.docker.compose.enabled=false", "management.server.port=0"})
@Import(PostgresTestConfiguration.class)
class SpringdocLocalIT {
    @Test
    void servesSwaggerUiAndThePublicDocumentWithoutTestRoutes(@LocalServerPort int port) {
        var client = ProbeConfiguration.client(port);
        var page = client.get().uri("/swagger-ui/index.html").retrieve().toEntity(String.class);
        assertThat(page.getStatusCode().value()).isEqualTo(200);
        assertThat(page.getBody()).contains("swagger-ui-bundle.js");
        var script = client.get()
                .uri("/swagger-ui/swagger-initializer.js")
                .retrieve()
                .body(String.class);
        assertThat(script).contains("/v3/api-docs/swagger-config").doesNotContain("petstore.swagger.io");
        var config = client.get().uri("/v3/api-docs/swagger-config").retrieve().body(JsonNode.class);
        assertThat(config.get("urls").valueStream().map(entry -> entry.get("url")
                        .asString()))
                .containsExactlyInAnyOrder("/v3/api-docs", "/v3/api-docs/operations");
        assertThat(config.get("urls.primaryName").asString()).isEqualTo("public");
        var document = client.get().uri("/v3/api-docs").retrieve().body(JsonNode.class);
        assertThat(OpenApiSchema.DOCUMENT.validate(document)).isEmpty();
        assertThat(document.get("paths").propertyNames())
                .allMatch(path -> path.startsWith("/v1/") && !path.startsWith("/v1/probe/"));
    }
}
