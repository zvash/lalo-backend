package comms.shared.internal.web;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertAll;

import comms.PostgresTestConfiguration;
import fixture.web.ProbeConfiguration;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.cfg.JsonNodeFeature;
import tools.jackson.databind.json.JsonMapper;

@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "springdoc.api-docs.enabled=true")
@Import(PostgresTestConfiguration.class)
class OpenApiContractIT {
    private static final Path GENERATED = Path.of("target/openapi/openapi.json");
    private static final Path CURRENT = Path.of("api/openapi.json");
    private static final Path RELEASED = Path.of("api/released/openapi.json");
    private static final String UPDATE_HINT = "Run make openapi and commit api/openapi.json";
    private static final JsonMapper JSON = JsonMapper.builder()
            .enable(JsonNodeFeature.WRITE_PROPERTIES_SORTED)
            .enable(DeserializationFeature.FAIL_ON_TRAILING_TOKENS, DeserializationFeature.FAIL_ON_READING_DUP_TREE_KEY)
            .build();

    @MockitoBean
    JwtDecoder jwtDecoder;

    @Test
    void publicContractMatchesTheCurrentFileAndIsCompatibleWithTheLastRelease(@LocalServerPort int port)
            throws IOException {
        var response = ProbeConfiguration.client(port)
                .get()
                .uri("/v3/api-docs")
                .retrieve()
                .toEntity(String.class);
        assertThat(response.getStatusCode().value()).as(response.getBody()).isEqualTo(200);
        var document = JSON.readTree(response.getBody());
        var ids = new java.util.HashSet<String>();
        for (var path : document.get("paths"))
            for (var operation : path) {
                var id = operation.path("operationId").asString("");
                assertThat(id).matches("[a-z][A-Za-z0-9]*");
                assertThat(ids.add(id)).as(id).isTrue();
            }
        var schemas = document.at("/components/schemas");
        for (String name : schemas.propertyNames()) {
            if (!name.endsWith("Response") && !name.equals("InvitationResultItem")) continue;
            var schema = schemas.get(name);
            var required = new java.util.HashSet<>(schema.get("properties").propertyNames());
            switch (name) {
                case "MemberResponse" -> required.remove("details");
                case "MemberHitResponse" -> required.remove("email");
                case "MemberHighlightsResponse" -> required.clear();
            }
            assertThat(schema.path("required").valueStream().map(n -> n.asString()))
                    .as(name)
                    .containsExactlyInAnyOrderElementsOf(required);
        }
        var org = document.get("paths").get("/v1/orgs/{orgId}").get("get");
        assertThat(org.get("responses").get("403").toString())
                .contains("NOT_A_MEMBER")
                .doesNotContain("FORBIDDEN");
        assertThat(org.get("responses").get("404").toString()).contains("ORGANIZATION_NOT_FOUND");
        assertThat(org.toString()).doesNotContain("MEMBER_DETAILS_READ");
        var list = document.get("paths")
                .get("/v1/workspaces/{workspaceId}/members")
                .get("get");
        assertThat(list.at("/responses/200/content").toString()).contains("MemberResponse");
        assertThat(list.get("description").asString()).contains("Member details require MEMBER_DETAILS_READ");
        assertThat(list.at("/responses/403").toString()).contains("FORBIDDEN", "NOT_A_MEMBER");
        var generated = JSON.writerWithDefaultPrettyPrinter().writeValueAsString(document) + "\n";
        Files.createDirectories(GENERATED.getParent());
        Files.writeString(GENERATED, generated);

        assertThat(OpenApiSchema.DOCUMENT.validate(document)).isEmpty();
        assertThat(document.get("paths").propertyNames())
                .allMatch(path -> path.startsWith("/v1/") && !path.startsWith("/v1/probe/"));

        assertAll(() -> checkCurrentContract(document, generated), () -> {
            var report = Oasdiff.assertCompatible(Files.readString(RELEASED), generated);
            LoggerFactory.getLogger(OpenApiContractIT.class).info("oasdiff against {}\n{}", RELEASED, report);
        });
    }

    private static void checkCurrentContract(JsonNode document, String generated) throws IOException {
        if (Boolean.getBoolean("comms.openapi.update")) {
            Files.createDirectories(CURRENT.getParent());
            Files.writeString(CURRENT, generated);
        } else {
            assertThat(CURRENT).as(UPDATE_HINT).isRegularFile();
            assertThat(document).as(UPDATE_HINT).isEqualTo(JSON.readTree(Files.readString(CURRENT)));
        }
    }
}
