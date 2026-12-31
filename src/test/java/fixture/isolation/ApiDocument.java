package fixture.isolation;

import com.networknt.schema.*;
import fixture.isolation.Operation.Parameter;
import java.nio.file.*;
import java.util.*;
import java.util.regex.Pattern;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

public final class ApiDocument {
    static final JsonMapper JSON = JsonMapper.builder()
            .enable(tools.jackson.core.StreamReadFeature.STRICT_DUPLICATE_DETECTION)
            .build();
    private static final SchemaRegistry REGISTRY = SchemaRegistry.withDefaultDialect(
            SpecificationVersion.DRAFT_2020_12, r -> r.schemaLoader(l -> l.fetchRemoteResources(false)));
    private final JsonNode root;
    private final Map<String, Operation> operations = new LinkedHashMap<>();
    final List<String> problems = new ArrayList<>();

    public static ApiDocument contract() throws java.io.IOException {
        return parse(Files.readString(Path.of("api/openapi.json")));
    }

    public static ApiDocument parse(String json) {
        return new ApiDocument(JSON.readTree(json));
    }

    public Set<String> keys() {
        return Collections.unmodifiableSet(operations.keySet());
    }

    public Operation get(String key) {
        return operations.get(key);
    }

    public Collection<Operation> operations() {
        return Collections.unmodifiableCollection(operations.values());
    }

    private ApiDocument(JsonNode root) {
        this.root = root;
        var shapes = new HashSet<String>();
        var paths = root.path("paths");
        for (String path : new TreeSet<>(paths.propertyNames())) {
            if (!shapes.add(path.replaceAll("\\{[^}]+}", "{}"))) problems.add(path + ": ambiguous path.");
            var item = paths.get(path);
            for (String field : new TreeSet<>(item.propertyNames())) {
                if (Set.of("summary", "description", "servers", "parameters").contains(field) || field.startsWith("x-"))
                    continue;
                String method = field.toUpperCase(Locale.ROOT);
                if (!Set.of("get", "post", "delete", "patch", "put").contains(field))
                    problems.add(method + " " + path + ": unsupported method or path item.");
                try {
                    var op = item.get(field);
                    var params = new LinkedHashMap<String, Parameter>();
                    for (var level : List.of(item, op)) {
                        var seen = new HashSet<String>();
                        for (var raw : level.path("parameters")) {
                            var node = resolve(raw);
                            String name = node.get("name").asString(),
                                    in = node.get("in").asString();
                            String key = in + ":" + name;
                            if (!seen.add(key)) problems.add(path + ": duplicate " + name + ".");
                            params.put(
                                    key,
                                    new Parameter(
                                            name,
                                            in,
                                            node.path("required").asBoolean(false),
                                            resolve(node.path("schema"))
                                                    .path("format")
                                                    .asString("")));
                        }
                    }
                    var vars = new HashSet<String>();
                    var matcher = Pattern.compile("\\{([^}]+)}").matcher(path);
                    while (matcher.find())
                        if (!vars.add(matcher.group(1)) || !params.containsKey("path:" + matcher.group(1)))
                            problems.add(path + ": invalid path parameter.");
                    for (var p : params.values()) {
                        boolean valid =
                                switch (p.in()) {
                                    case "path" -> vars.contains(p.name()) && p.required();
                                    case "query" ->
                                        !p.required()
                                                || p.format().equals("uuid")
                                                || ((vars.contains("orgId") || vars.contains("workspaceId"))
                                                        && p.name().equals("q"));
                                    case "header" ->
                                        p.name().equals("Idempotency-Key")
                                                && p.format().equals("uuid");
                                    default -> false;
                                };
                        if (!valid
                                || (p.name().equals("orgId") || p.name().equals("workspaceId"))
                                        && !(p.in().equals("path") && p.format().equals("uuid")))
                            problems.add(path + ": unsupported input " + p.name() + ".");
                    }
                    var body = resolve(op.path("requestBody"));
                    var schema = body.at("/content/application~1json/schema");
                    if (op.has("requestBody") && schema.isMissingNode())
                        problems.add(path + ": unsupported request body.");
                    var security = op.has("security") ? op.get("security") : root.path("security");
                    boolean anonymous = security.isEmpty();
                    for (var s : security) anonymous |= s.isEmpty();
                    var operation = new Operation(
                            method,
                            path,
                            List.copyOf(params.values()),
                            schema,
                            body.path("required").asBoolean(false),
                            anonymous);
                    operations.put(operation.key(), operation);
                } catch (RuntimeException e) {
                    problems.add(method + " " + path + ": invalid operation or unresolved reference.");
                }
            }
        }
    }

    private JsonNode resolve(JsonNode node) {
        var seen = new HashSet<String>();
        while (node.has("$ref")) {
            String ref = node.get("$ref").asString();
            if (!ref.startsWith("#/") || !seen.add(ref)) throw new IllegalArgumentException();
            node = root.at(ref.substring(1));
            if (node.isMissingNode()) throw new IllegalArgumentException();
        }
        return node;
    }

    Set<String> bodyResources(Operation op) {
        var pointers = new HashSet<String>();
        var properties = resolve(op.schema()).path("properties");
        for (String field : properties.propertyNames()) {
            var property = resolve(properties.get(field));
            if ("uuid".equals(property.at("/items/format").asString(""))) pointers.add("/" + field + "/0");
            if (!field.equals("clientMessageId")
                    && "uuid".equals(property.path("format").asString(""))
                    && "string".equals(property.path("type").asString(""))) pointers.add("/" + field);
        }
        return pointers;
    }

    public boolean valid(Operation op, Object sample) {
        if (op.schema().isMissingNode()) return sample == null;
        try {
            var wrapper = JSON.createObjectNode();
            wrapper.set("components", root.path("components"));
            wrapper.putArray("allOf").add(op.schema());
            resolve(op.schema());
            return REGISTRY.getSchema(wrapper)
                    .validate(JSON.valueToTree(sample))
                    .isEmpty();
        } catch (RuntimeException e) {
            return false;
        }
    }
}
