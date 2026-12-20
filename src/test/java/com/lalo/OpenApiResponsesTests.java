package com.lalo;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.File;
import java.util.Set;
import java.util.function.BiConsumer;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

class OpenApiResponsesTests {
    private static final Set<String> VERBS =
            Set.of("get", "post", "put", "patch", "delete", "head", "options", "trace");

    @Test
    void successes() {
        forEachOperation((operation, responses) ->
                assertThat(responses.propertyNames()).as(operation).anyMatch(code -> code.startsWith("2")));
    }

    @Test
    @DisplayName("BC-09 operations without a path variable document no 404")
    void fixedPaths() {
        forEachOperation((operation, responses) -> {
            if (!operation.contains("{"))
                assertThat(responses.has("404")).as(operation).isFalse();
        });
    }

    @Test
    @DisplayName("TRD 9.5 operations with a path variable keep a specific 404")
    void resourcePaths() {
        forEachOperation((operation, responses) -> {
            if (!operation.contains("{")) return;
            var response = responses.path("404");
            var description = response.has("$ref")
                    ? response.get("$ref").asString()
                    : response.path("description").asString("");
            assertThat(description).as(operation).isNotBlank().doesNotContainPattern("\\bNOT_FOUND\\b");
        });
    }

    private static void forEachOperation(BiConsumer<String, JsonNode> check) {
        var paths = new JsonMapper().readTree(new File("api/openapi.json")).get("paths");
        for (var path : paths.propertyNames()) {
            for (var verb : paths.get(path).propertyNames()) {
                if (VERBS.contains(verb))
                    check.accept(verb + " " + path, paths.get(path).get(verb).path("responses"));
            }
        }
    }
}
