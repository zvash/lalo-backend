package comms.shared.internal.web;

import static org.assertj.core.api.Assertions.assertThat;

import fixture.web.ProbeConfiguration;
import fixture.web.ProbeWebTest;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.MediaType;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@ProbeWebTest
class OpenApiDocumentIT {
    private JsonNode document;
    private String json;

    @BeforeEach
    void loadDocument(@LocalServerPort int port) {
        var client = ProbeConfiguration.client(port);
        var response = client.get().uri("/v3/api-docs").retrieve().toEntity(String.class);
        assertThat(response.getStatusCode().value()).as(response.getBody()).isEqualTo(200);
        assertThat(response.getHeaders().getContentType()).isEqualTo(MediaType.APPLICATION_JSON);
        json = response.getBody();
        document = new JsonMapper().readTree(json);
    }

    @Test
    void generatesAStablePublicOpenApi31Document(@LocalServerPort int port) {
        assertThat(OpenApiSchema.DOCUMENT.validate(document)).isEmpty();
        assertThat(document.get("openapi").asString()).isEqualTo("3.1.0");
        assertThat(document.at("/info/title").asString()).isEqualTo("Messaging API");
        assertThat(document.at("/info/version").asString()).isEqualTo("1");
        assertThat(document.at("/servers/0/url").asString()).isEqualTo("/");
        assertThat(document.get("paths").propertyNames()).allMatch(path -> path.startsWith("/v1/"));
        var repeated = ProbeConfiguration.client(port)
                .get()
                .uri("/v3/api-docs")
                .retrieve()
                .body(String.class);
        assertThat(repeated).isEqualTo(json);
    }

    @Test
    void invitationNulls() {
        for (String path : List.of(
                "InvitationResultItem/properties/invitationId",
                "InvitationResultItem/properties/expiresAt",
                "InvitationResponse/properties/acceptedAt",
                "InvitationResponse/properties/acceptedBy")) {
            assertThat(document.at("/components/schemas/" + path + "/type")
                            .valueStream()
                            .map(JsonNode::asString))
                    .containsExactlyInAnyOrder("string", "null");
        }
    }

    @Test
    void requiresBearerAuthenticationExceptForInvitationPreview() {
        var bearer = document.at("/components/securitySchemes/bearerAuth");
        assertThat(bearer.get("type").asString()).isEqualTo("http");
        assertThat(bearer.get("scheme").asString()).isEqualTo("bearer");
        assertThat(bearer.get("bearerFormat").asString()).isEqualTo("JWT");
        assertThat(document.at("/security/0/bearerAuth").isArray()).isTrue();
        var paths = document.get("paths");
        var preview = paths.get("/v1/invitations/{token}").get("get");
        assertThat(preview.get("security").isArray()).isTrue();
        assertThat(preview.get("security").isEmpty()).isTrue();
        assertThat(preview.get("responses").propertyNames())
                .doesNotContain("403", "401")
                .contains("404", "409", "410", "429");
        for (var operation : paths.get("/v1/me").values()) {
            assertThat(operation.has("parameters")).isFalse();
            assertThat(operation.at("/responses/403/$ref").asString())
                    .isEqualTo("#/components/responses/EMAIL_NOT_VERIFIED");
            assertThat(operation.at("/responses/409/$ref").asString())
                    .isEqualTo("#/components/responses/PROFILE_EMAIL_CONFLICT");
        }
        assertThat(paths.get("/v1/invitations/{token}/accept").get("post").has("security"))
                .isFalse();
    }

    @Test
    void documentsCursorAndLimitAsOptionalQueryParameters() {
        var parameters = document.get("paths")
                .get("/v1/probe/items")
                .at("/get/parameters")
                .values();
        assertThat(parameters).extracting(p -> p.get("name").asString()).containsExactlyInAnyOrder("cursor", "limit");
        for (var parameter : parameters) {
            assertThat(parameter.get("in").asString()).isEqualTo("query");
            assertThat(parameter.path("required").asBoolean(false)).isFalse();
            var schema = parameter.get("schema");
            if (parameter.get("name").asString().equals("limit")) {
                assertThat(schema.path("minimum").asInt()).isEqualTo(1);
                assertThat(schema.path("maximum").asInt()).isEqualTo(100);
                assertThat(schema.path("default").asInt()).isEqualTo(50);
            } else {
                assertThat(schema.path("maxLength").asInt()).isEqualTo(512);
            }
        }
    }

    @Test
    void documentsTheRequiredKeyAndRetryErrorsOnlyForOptedInPosts() {
        var paths = document.get("paths");
        var create = paths.get("/v1/probe/groups").get("post");
        assertThat(create.get("parameters").values()).singleElement().satisfies(header -> {
            assertThat(header.path("name").asString()).isEqualTo("Idempotency-Key");
            assertThat(header.path("in").asString()).isEqualTo("header");
            assertThat(header.path("required").asBoolean()).isTrue();
            assertThat(header.at("/schema/format").asString()).isEqualTo("uuid");
        });
        for (String code : List.of("409", "422")) {
            assertThat(create.at("/responses/" + code + "/content/application~1problem+json/schema/$ref")
                            .asString())
                    .isEqualTo("#/components/schemas/Problem");
        }
        assertThat(create.at("/responses/409/headers/Retry-After/schema/type").asString())
                .isEqualTo("integer");
        var echo = paths.get("/v1/probe/echo").get("post");
        assertThat(create.at("/responses/409/description").asString()).contains("PROFILE_EMAIL_CONFLICT");
        assertThat(echo.toString()).doesNotContain("Idempotency-Key", "422");
        assertThat(echo.at("/responses/409/$ref").asString())
                .isEqualTo("#/components/responses/PROFILE_EMAIL_CONFLICT");
    }

    @Test
    void documentsRateLimitsOnlyOnLimitedOperations() {
        var paths = document.get("paths");
        for (String method : List.of("get", "post")) {
            var response = paths.get("/v1/probe/limited").get(method).at("/responses/429");
            assertThat(response.at("/content/application~1problem+json/schema/$ref")
                            .asString())
                    .isEqualTo("#/components/schemas/Problem");
            var header = response.at("/headers/Retry-After");
            assertThat(header.path("required").asBoolean()).isTrue();
            assertThat(header.at("/schema/type").asString()).isEqualTo("integer");
            assertThat(header.at("/schema/minimum").asInt()).isOne();
        }
        assertThat(paths.get("/v1/probe/items").at("/get/responses").has("429")).isFalse();
    }

    @Test
    void usesSharedProblemResponsesAndAdds413OnlyForBodies() {
        var paths = document.get("paths");
        var responses = paths.get("/v1/probe/groups").at("/post/responses");
        assertProblemSchema(document, responses.get("400"), "ValidationProblem");
        for (var status : List.of("401", "413", "500")) {
            assertProblemSchema(document, responses.get(status), "Problem");
        }
        assertThat(responses.has("404")).isFalse();
        var conversation = paths.get("/v1/probe/conversations/{id}").at("/get/responses");
        assertProblemSchema(document, conversation.get("404"), "Problem");
        assertThat(conversation.has("413")).isFalse();
    }

    @Test
    void describesProblemDetailsAndOptionalFieldErrors() {
        var schemas = document.at("/components/schemas");
        var problem = schemas.get("Problem");
        assertThat(problem.get("type").asString()).isEqualTo("object");
        assertThat(problem.get("required").values())
                .extracting(node -> node.asString())
                .containsExactlyInAnyOrder("type", "title", "status", "code", "traceId");
        assertThat(problem.at("/properties/code/type").asString()).isEqualTo("string");
        assertThat(problem.at("/properties/code/pattern").asString()).isEqualTo("^[A-Z][A-Z0-9_]*$");
        assertThat(problem.at("/properties/code").has("enum")).isFalse();
        assertThat(problem.at("/properties/traceId/pattern").asString()).isEqualTo("^[0-9a-f]{32}$");
        assertThat(schemas.at("/ValidationProblem/allOf/0/$ref").asString()).isEqualTo("#/components/schemas/Problem");
        assertThat(schemas.at("/ValidationProblem/properties/errors/items/$ref").asString())
                .isEqualTo("#/components/schemas/FieldViolation");
        assertThat(schemas.at("/FieldViolation/properties").propertyNames())
                .containsExactlyInAnyOrder("field", "reason", "message");
    }

    private static void assertProblemSchema(JsonNode document, JsonNode response, String schema) {
        var ref = response.get("$ref").asString();
        assertThat(ref).startsWith("#/components/responses/");
        assertThat(document.at(ref.substring(1))
                        .at("/content/application~1problem+json/schema/$ref")
                        .asString())
                .isEqualTo("#/components/schemas/" + schema);
    }
}
