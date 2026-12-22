package com.lalo.shared.internal.web;

import static org.assertj.core.api.Assertions.assertThat;

import com.lalo.PostgresTestConfiguration;
import fixture.web.ProbeConfiguration;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import tools.jackson.databind.JsonNode;

@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "springdoc.api-docs.enabled=true")
@Import(PostgresTestConfiguration.class)
class OperationsDocumentIT {
    /** For people only. Never commit it to api/ and never compare it with the released contract (TRD 9.1). */
    private static final Path GENERATED = Path.of("target/openapi/operations.json");

    @MockitoBean
    JwtDecoder jwtDecoder;

    @Test
    @DisplayName("TRD 9.1: the operations group is private and the public document has only /v1")
    void separateDocuments(@LocalServerPort int port) throws IOException {
        var client = ProbeConfiguration.client(port);
        var operations = client.get().uri("/v3/api-docs/operations").retrieve().body(JsonNode.class);
        assertThat(OpenApiSchema.DOCUMENT.validate(operations)).isEmpty();
        assertThat(operations.get("paths").propertyNames())
                .containsExactlyInAnyOrder("/ops/v1/search/indexes", "/ops/v1/search/indexes/{index}/rebuild");
        assertThat(operations
                        .at("/paths/~1ops~1v1~1search~1indexes~1{index}~1rebuild/post/responses")
                        .propertyNames())
                .contains("202", "401", "403", "404", "503");
        Files.createDirectories(GENERATED.getParent());
        Files.writeString(GENERATED, operations.toPrettyString() + "\n");

        var published = client.get().uri("/v3/api-docs").retrieve().body(JsonNode.class);
        assertThat(published.get("paths").propertyNames()).isNotEmpty().allMatch(path -> path.startsWith("/v1/"));
        assertThat(published.toString()).doesNotContain("/ops/", "SearchIndexResponse", "lalo-operator");
    }
}
