package fixture.organizations;

import static org.assertj.core.api.Assertions.*;

import fixture.identity.AccessRequests;
import java.util.*;
import org.springframework.http.*;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

public class OrgRequests extends AccessRequests {
    private static final JsonMapper JSON = new JsonMapper();
    public final String workspacePath = "/v1/workspaces/" + workspace.value();
    public final String path = "/v1/orgs/" + org.value();

    public OrgRequests(int port) {
        super(port);
    }

    public static String slug() {
        return "org-" + UUID.randomUUID().toString().replace("-", "");
    }

    public ResponseEntity<String> send(String method, String path, Object body, UUID key) {
        var req = client.method(HttpMethod.valueOf(method)).uri(path).headers(h -> h.setBearerAuth(token));
        if (key != null) req.header("Idempotency-Key", key.toString());
        if (body != null) req.contentType(MediaType.APPLICATION_JSON).body(JSON.writeValueAsString(body));
        return req.retrieve().toEntity(String.class);
    }

    public comms.shared.WorkspaceId firstWorkspace(comms.shared.OrgId id) {
        return new comms.shared.WorkspaceId(UUID.fromString(expect(get("/v1/me/workspaces"), 200)
                .valueStream()
                .filter(r -> r.get("orgId").asString().equals(id.value().toString()))
                .findFirst()
                .orElseThrow()
                .get("workspaceId")
                .asString()));
    }

    public ResponseEntity<String> create(String slug, UUID key) {
        return send("POST", "/v1/orgs", Map.of("slug", slug, "name", " Acme "), key);
    }

    public ResponseEntity<String> patch(String path, Object body) {
        return send("PATCH", path, body, null);
    }

    public static JsonNode expect(ResponseEntity<String> response, int status) {
        assertThat(response.getStatusCode().value()).as(response.getBody()).isEqualTo(status);
        return response.getBody() == null ? JSON.nullNode() : JSON.readTree(response.getBody());
    }

    public static void error(ResponseEntity<String> response, int status, String code) {
        assertThat(expect(response, status).path("code").asString()).isEqualTo(code);
    }

    public ResponseEntity<String> role(String path, comms.shared.UserId user, String role) {
        return patch(path + "/members/" + user.value(), Map.of("role", role));
    }

    public ResponseEntity<String> remove(String path, comms.shared.UserId user) {
        return send("DELETE", path + "/members/" + user.value(), null, null);
    }

    public ResponseEntity<String> leave(String path) {
        return send("POST", path + "/leave", null, null);
    }
}
