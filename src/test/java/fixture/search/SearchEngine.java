package fixture.search;

import comms.shared.UserId;
import comms.shared.WorkspaceId;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Reads and changes OpenSearch directly, without the client under test. Test data only. */
public final class SearchEngine {
    private static final JsonMapper JSON = new JsonMapper();
    private static final HttpClient HTTP = HttpClient.newHttpClient();
    private final String base;

    public SearchEngine(String base) {
        this.base = base;
    }

    public JsonNode call(String method, String path, @Nullable String body, int... accepted) {
        try {
            var response = HTTP.send(
                    HttpRequest.newBuilder(URI.create(base + path))
                            .timeout(Duration.ofSeconds(30))
                            .header("Content-Type", "application/json")
                            .method(
                                    method,
                                    body == null
                                            ? HttpRequest.BodyPublishers.noBody()
                                            : HttpRequest.BodyPublishers.ofString(body))
                            .build(),
                    HttpResponse.BodyHandlers.ofString());
            int status = response.statusCode();
            if (status >= 300 && java.util.Arrays.stream(accepted).noneMatch(code -> code == status))
                throw new AssertionError(method + " " + path + " answered " + status + ": " + response.body());
            return response.body().isEmpty() ? JSON.createObjectNode() : JSON.readTree(response.body());
        } catch (java.io.IOException failure) {
            throw new java.io.UncheckedIOException(failure);
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(interrupted);
        }
    }

    /** What a search sees: it depends on the refresh, unlike a GET by ID. */
    public List<JsonNode> search(String index, WorkspaceId org, String query) {
        var body = """
                {"size":10000,"version":true,"query":{"bool":{"filter":[{"term":{"workspace_id":"%s"}}],"must":[%s]}}}
                """.formatted(org.value(), query);
        return call("POST", "/" + index + "/_search?routing=" + org.value(), body)
                .at("/hits/hits")
                .valueStream()
                .toList();
    }

    public List<JsonNode> all(String index, WorkspaceId org) {
        return search(index, org, "{\"match_all\":{}}");
    }

    public boolean finds(String index, WorkspaceId org, UUID message) {
        return search(index, org, "{\"ids\":{\"values\":[\"" + message + "\"]}}")
                        .size()
                == 1;
    }

    /** Empty when the document does not exist. Realtime: no refresh needed. */
    public JsonNode document(String index, WorkspaceId org, String id) {
        return call("GET", "/" + index + "/_doc/" + id + "?routing=" + org.value(), null, 404);
    }

    public void refresh(String index) {
        call("POST", "/" + index + "/_refresh", null);
    }

    /** Simulates a lost write. */
    public void drop(String index, WorkspaceId org, String id) {
        call("DELETE", "/" + index + "/_doc/" + id + "?refresh=true&routing=" + org.value(), null);
    }

    /** Forget deleted versions at once, as OpenSearch does after 60 seconds. */
    public void forgetDeletes(String index, String after) {
        call("PUT", "/" + index + "/_settings", "{\"index\":{\"gc_deletes\":\"" + after + "\"}}");
    }

    public List<String> tokens(String index, String field, String text) {
        var body = JSON.createObjectNode().put("field", field).put("text", text);
        return call("POST", "/" + index + "/_analyze", body.toString())
                .get("tokens")
                .valueStream()
                .map(token -> token.get("token").asString())
                .toList();
    }

    public static String member(WorkspaceId org, UserId user) {
        return org.value() + ":" + user.value();
    }
}
