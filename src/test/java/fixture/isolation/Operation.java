package fixture.isolation;

import java.util.*;
import tools.jackson.databind.JsonNode;

public record Operation(
        String method,
        String path,
        List<Parameter> parameters,
        JsonNode schema,
        boolean bodyRequired,
        boolean anonymous) {
    public record Parameter(String name, String in, boolean required, String format) {}

    public String key() {
        return method + " " + path;
    }

    public boolean has(String name) {
        return parameters.stream().anyMatch(p -> p.name.equals(name));
    }

    public boolean tenant() {
        return has("orgId") || has("workspaceId");
    }

    public List<Parameter> resources() {
        return parameters.stream()
                .filter(p -> !p.name.equals("orgId")
                        && !p.name.equals("workspaceId")
                        && p.format.equals("uuid")
                        && !p.in.equals("header"))
                .toList();
    }
}
