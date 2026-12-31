package comms;

import static org.assertj.core.api.Assertions.*;

import java.util.*;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.*;
import tools.jackson.databind.json.JsonMapper;

class OrganizationIdentityContractTests {
    @Test
    void organizationNames() throws Exception {
        var root = new JsonMapper().readTree(new java.io.File("api/openapi.json"));
        var paths = root.get("paths");
        for (String path : paths.propertyNames())
            if (path.startsWith("/v1/orgs") || path.startsWith("/v1/workspaces/") || path.endsWith("/accept"))
                check(paths.get(path), root, new HashSet<>());
        assertThat(root.at("/components/schemas/MeResponse/properties").propertyNames())
                .contains("fullName", "displayName");
        assertThat(root.at("/components/schemas").toString()).contains("inviterName");
    }

    void check(JsonNode node, JsonNode root, Set<String> seen) {
        if (node.has("$ref")) {
            String ref = node.get("$ref").asString();
            if (seen.add(ref)) check(root.at(ref.substring(1)), root, seen);
        }
        if (node.has("properties"))
            assertThat(node.get("properties").propertyNames()).doesNotContain("fullName", "displayName");
        for (var child : node) check(child, root, seen);
    }
}
