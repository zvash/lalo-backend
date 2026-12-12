package com.lalo.shared.internal.web;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

class OpenApiSchemaTests {
    @Test
    void followsDynamicReferencesIntoNestedDraft202012Schemas() {
        var document = new JsonMapper().readTree("""
                {"openapi":"3.1.0","info":{"title":"Example","version":"1"},"paths":{},
                 "components":{"schemas":{"Pair":{"type":"array","prefixItems":[{"type":"string"}]}}}}
                """);
        assertThat(OpenApiSchema.DOCUMENT.validate(document)).isEmpty();

        var item = (ObjectNode) document.at("/components/schemas/Pair/prefixItems/0");
        item.put("type", "not-a-type");
        assertThat(OpenApiSchema.DOCUMENT.validate(document)).isNotEmpty();
    }

    @Test
    void rejectsMissingApiMetadata() {
        var document = new JsonMapper().readTree("""
                {"openapi":"3.1.0","paths":{}}
                """);
        assertThat(OpenApiSchema.DOCUMENT.validate(document)).isNotEmpty();
    }
}
