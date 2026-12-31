package fixture.identity;

import comms.shared.OrgId;
import comms.shared.UserId;
import fixture.web.ProbeConfiguration;
import fixture.web.ProblemAssertions;
import java.util.Locale;
import java.util.UUID;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.client.RestClient;

public class AccessRequests {
    public final String token = "test-" + UUID.randomUUID();
    public final OrgId org = new OrgId(UUID.randomUUID());
    public final comms.shared.WorkspaceId workspace = fixture.organizations.MembershipRows.workspace(org);
    public final String base = "/v1/orgs/" + org.value() + "/probe";
    public final RestClient client;
    public final UserId user;

    public AccessRequests(int port) {
        client = ProbeConfiguration.client(port);
        user = Callers.userId(client, token);
    }

    public ResponseEntity<String> get(String path) {
        return client.get()
                .uri(path)
                .headers(h -> h.setBearerAuth(token))
                .retrieve()
                .toEntity(String.class);
    }

    public ResponseEntity<String> post(String path, UUID key) {
        return client.post()
                .uri(path)
                .headers(h -> h.setBearerAuth(token))
                .header("Idempotency-Key", key.toString())
                .contentType(MediaType.APPLICATION_JSON)
                .body("{}")
                .retrieve()
                .toEntity(String.class);
    }

    public static void denied(ResponseEntity<String> result, String path, String code) {
        var title =
                switch (code) {
                    case "NOT_A_MEMBER" -> "You are no longer a member of this organization.";
                    case "FORBIDDEN" -> "You cannot do this.";
                    case "THING_NOT_FOUND" -> "We could not find this thing.";
                    case "ORGANIZATION_NOT_FOUND" -> "We could not find this organization.";
                    default -> throw new AssertionError(code);
                };
        int status = code.endsWith("NOT_FOUND") ? 404 : 403;
        ProblemAssertions.assertProblem(result, status, """
{"type":"https://docs.app.example/errors/%s","status":%d,"title":"%s","code":"%s","instance":"%s"}
""".formatted(
                        code.toLowerCase(Locale.ROOT).replace('_', '-'), status, title, code, path));
    }
}
