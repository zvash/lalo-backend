package fixture.isolation;

import fixture.web.ProbeConfiguration;
import java.util.*;
import org.springframework.http.*;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.JsonNode;

public class IsolationClient {
    // A tenant probe sends both the real and missing-resource request. Pace the
    // fixture before the next burst so the production quota cannot mask an access error.
    private final Map<Actor, Integer> messageAttempts = new EnumMap<>(Actor.class);

    private void paceMessages(Actor actor, String method, String path) {
        if (actor == null || method.equals("GET") || !path.contains("/conversations/") || !path.contains("/messages"))
            return;
        if (messageAttempts.getOrDefault(actor, 0) == 10) {
            try {
                Thread.sleep(1050);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                throw new AssertionError("Interrupted while waiting for the message quota", interrupted);
            }
            messageAttempts.put(actor, 0);
        }
        messageAttempts.merge(actor, 1, Integer::sum);
    }

    public final int port;
    private final RestClient client;
    private final TokenSource tokens;

    public IsolationClient(int port, TokenSource tokens) {
        this.port = port;
        client = ProbeConfiguration.client(port);
        this.tokens = tokens;
    }

    public record Reply(String path, int status, HttpHeaders headers, JsonNode body) {
        public JsonNode expect(int expected) {
            if (status != expected) throw new AssertionError("Expected " + expected + ", received " + status);
            return body;
        }

        @Override
        public String toString() {
            return "HTTP " + status;
        }
    }

    public Reply send(Actor actor, String method, String path, Object payload) {
        return send(
                actor,
                method,
                path,
                payload,
                method.equals("POST") ? UUID.randomUUID().toString() : null);
    }

    public Reply send(Actor actor, String method, String path, Object payload, String key) {
        try {
            paceMessages(actor, method, path);
            var req = client.method(HttpMethod.valueOf(method)).uri(path);
            if (actor != null) req.headers(h -> h.setBearerAuth(tokens.token(actor)));
            if (key != null) req.header("Idempotency-Key", key);
            if (payload != null) req.contentType(MediaType.APPLICATION_JSON).body(payload);
            var resp = req.retrieve().toEntity(String.class);
            return new Reply(
                    path.split("\\?")[0],
                    resp.getStatusCode().value(),
                    resp.getHeaders(),
                    resp.hasBody() ? ApiDocument.JSON.readTree(resp.getBody()) : ApiDocument.JSON.nullNode());
        } catch (RuntimeException e) {
            throw new AssertionError(method + " request or JSON decoding failed");
        }
    }

    public Reply request(Operation op, Actor actor, String org, Map<String, String> ids, Object body) {
        return request(op, actor, org, ids, body, Map.of());
    }

    public Reply request(
            Operation op, Actor actor, String org, Map<String, String> ids, Object body, Map<String, String> query) {
        String path = op.path().replace("{orgId}", org).replace("{workspaceId}", org);
        for (var p : op.resources()) {
            if (p.in().equals("query") && !p.required() && !ids.containsKey(p.name())) continue;
            String id = Objects.requireNonNull(ids.get(p.name()));
            path = p.in().equals("path")
                    ? path.replace("{" + p.name() + "}", id)
                    : path + (path.contains("?") ? "&" : "?") + p.name() + "=" + id;
        }
        for (var sample : query.entrySet())
            path += (path.contains("?") ? "&" : "?") + sample.getKey() + "="
                    + java.net.URLEncoder.encode(sample.getValue(), java.nio.charset.StandardCharsets.UTF_8);
        for (var entry : ids.entrySet()) {
            if (entry.getKey().startsWith("/")) {
                var copy = (tools.jackson.databind.node.ObjectNode)
                        ApiDocument.JSON.valueToTree(body).deepCopy();
                var pointer = entry.getKey();
                if (pointer.endsWith("/0"))
                    copy.withArray(pointer.substring(1, pointer.length() - 2))
                            .set(0, ApiDocument.JSON.valueToTree(Objects.requireNonNull(entry.getValue())));
                else copy.put(pointer.substring(1), Objects.requireNonNull(entry.getValue()));
                body = copy;
            }
        }
        return send(
                actor,
                op.method(),
                path,
                body,
                op.has("Idempotency-Key") ? UUID.randomUUID().toString() : null);
    }

    public JsonNode get(Actor actor, String path) {
        return send(actor, "GET", path, null).expect(200);
    }

    public List<JsonNode> pages(Actor actor, String path) {
        return pages(actor, path, ignored -> {});
    }

    public List<JsonNode> pages(Actor actor, String path, java.util.function.Consumer<Reply> inspect) {
        var rows = new ArrayList<JsonNode>();
        String cursor = null;
        var seen = new HashSet<String>();
        do {
            var reply = send(actor, "GET", path + "?limit=2" + (cursor == null ? "" : "&cursor=" + cursor), null);
            inspect.accept(reply);
            var page = reply.expect(200);
            if (!page.path("items").isArray() || !page.has("nextCursor")) throw new AssertionError("Invalid page");
            page.get("items").forEach(rows::add);
            cursor = page.get("nextCursor").asString(null);
            if (!seen.add(cursor) || seen.size() > 100) throw new AssertionError("Invalid paging");
        } while (cursor != null);
        return rows;
    }
}
