package comms;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.File;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.FieldSource;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

class OrganizationErrorCodesContractTests {
    private static final JsonNode PATHS =
            new JsonMapper().readTree(new File("api/openapi.json")).path("paths");
    private static final String MEMBER = "/v1/workspaces/{workspaceId}/members/{userId}";

    record Case(String requirement, String verb, String path, String status, List<String> codes) {
        @Override
        public String toString() {
            return requirement + " " + verb + " " + path + " " + status + " " + codes;
        }
    }

    static final List<Case> CASES = List.of(
            new Case(
                    "ORG-01",
                    "post",
                    "/v1/orgs",
                    "409",
                    List.of("SLUG_TAKEN", "IDEMPOTENCY_KEY_IN_USE", "PROFILE_EMAIL_CONFLICT")),
            new Case("ORG-02", "patch", "/v1/orgs/{orgId}", "409", List.of("SLUG_TAKEN", "PROFILE_EMAIL_CONFLICT")),
            new Case("ORG-08", "patch", MEMBER, "404", List.of("MEMBER_NOT_FOUND", "ORGANIZATION_NOT_FOUND")),
            new Case("ORG-08", "patch", MEMBER, "409", List.of("LAST_OWNER", "PROFILE_EMAIL_CONFLICT")),
            new Case("ORG-09", "delete", MEMBER, "404", List.of("MEMBER_NOT_FOUND", "ORGANIZATION_NOT_FOUND")),
            new Case(
                    "ORG-09",
                    "delete",
                    MEMBER,
                    "409",
                    List.of("CANNOT_REMOVE_SELF", "LAST_OWNER", "PROFILE_EMAIL_CONFLICT")),
            new Case(
                    "ORG-10",
                    "post",
                    "/v1/workspaces/{workspaceId}/leave",
                    "409",
                    List.of("LAST_OWNER", "PROFILE_EMAIL_CONFLICT")));

    @ParameterizedTest(name = "{0}")
    @FieldSource("CASES")
    void documentsEveryCode(Case c) {
        var response = PATHS.path(c.path()).path(c.verb()).path("responses").path(c.status());
        String description = response.has("$ref")
                ? response.get("$ref").asString().replace("#/components/responses/", "")
                : response.path("description").asString();
        for (String code : c.codes()) assertThat(description).containsPattern("\\b" + code + "\\b");
    }

    @Test
    @DisplayName("ORG-01 create keeps the organization schema and an optional Retry-After on conflict")
    void createResponses() {
        var responses = PATHS.path("/v1/orgs").at("/post/responses");
        assertThat(responses.at("/201/content/application~1json/schema/$ref").asString())
                .isEqualTo("#/components/schemas/OrganizationResponse");
        assertThat(responses.at("/409/headers/Retry-After").required("required").asBoolean())
                .isFalse();
    }
}
