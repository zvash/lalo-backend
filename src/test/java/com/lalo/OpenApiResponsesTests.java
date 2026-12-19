package com.lalo;

import static org.assertj.core.api.Assertions.*;

import java.util.*;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.*;
import tools.jackson.databind.json.JsonMapper;

class OpenApiResponsesTests {
    @Test
    void successes() throws Exception {
        var paths =
                new JsonMapper().readTree(new java.io.File("api/openapi.json")).get("paths");
        for (var path : paths.propertyNames()) {
            for (var verb : paths.get(path).propertyNames()) {
                var operation = paths.get(path).get(verb);
                if (!Set.of("get", "post", "put", "patch", "delete").contains(verb)) continue;
                assertThat(operation.path("responses").propertyNames())
                        .as(verb + " " + path)
                        .anyMatch(code -> code.startsWith("2"));
            }
        }
    }
}
