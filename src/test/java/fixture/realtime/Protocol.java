package fixture.realtime;

import static org.assertj.core.api.Assertions.assertThat;

import com.networknt.schema.*;
import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

public final class Protocol {
    private static final Map<String, Schema> SCHEMAS = load();

    private Protocol() {}

    private static Map<String, Schema> load() {
        var registry = SchemaRegistry.withDefaultDialect(
                SpecificationVersion.DRAFT_2020_12, r -> r.schemaLoader(l -> l.fetchRemoteResources(false)));
        var json = new JsonMapper();
        var result = new HashMap<String, Schema>();
        try (var files = Files.list(Path.of("api/realtime/schemas"))) {
            for (var file : files.filter(p -> p.toString().endsWith(".json")).toList()) {
                result.put(
                        file.getFileName().toString().replace(".json", ""),
                        registry.getSchema(json.readTree(Files.readString(file))));
            }
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
        return result;
    }

    public static void validate(JsonNode frame) {
        var schema = SCHEMAS.get(frame.path("type").asString());
        assertThat(schema).isNotNull();
        assertThat(schema.validate(frame)).isEmpty();
    }
}
