package comms.shared.internal.logging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.http.MediaType.APPLICATION_JSON;

import comms.identity.spi.MembershipStatus;
import comms.identity.spi.OrganizationRole;
import fixture.FreshLogging;
import fixture.identity.*;
import fixture.organizations.MembershipRows;
import fixture.realtime.RealtimeClient;
import fixture.web.ProbeConfiguration;
import fixture.web.ProbeConversations;
import fixture.web.ProbeWebTest;
import java.time.Duration;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.slf4j.event.Level;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@ExtendWith(OutputCaptureExtension.class)
class LogPrivacyIT {
    private static final String GROUPS = "/v1/probe/groups";
    private static final String MESSAGES = "/v1/probe/messages";
    private static final String LIMITED = "/v1/probe/limited";
    private static final String CONVERSATION = "/v1/probe/workspaces/{workspaceId}/conversations/{id}";
    private static final JsonMapper JSON = new JsonMapper();

    @Nested
    @ExtendWith(FreshLogging.class)
    @DirtiesContext
    @ProbeWebTest
    @Import(AccessProbeConfiguration.class)
    @TestPropertySource(properties = "logging.level.root=INFO")
    class Production {
        @Test
        void upgrade(@LocalServerPort int port, CapturedOutput output) {
            checkUpgrade(port, output, true);
        }

        @Test
        void audit(
                @LocalServerPort int port,
                CapturedOutput output,
                @Autowired MembershipRows memberships,
                @Autowired JdbcClient jdbc) {
            checkAudit(port, output, memberships, jdbc);
        }

        @Test
        @DisplayName("NFR-11: Logstash JSON at INFO keeps request data private")
        void json(@LocalServerPort int port, CapturedOutput output) {
            checkPrivacy(port, output, true);
        }
    }

    @Nested
    @ExtendWith(FreshLogging.class)
    @DirtiesContext
    @ProbeWebTest
    @Import(AccessProbeConfiguration.class)
    @ActiveProfiles("local")
    @TestPropertySource(properties = {"spring.docker.compose.enabled=false", "management.server.port=0"})
    class Local {
        @Test
        void upgrade(@LocalServerPort int port, CapturedOutput output) {
            checkUpgrade(port, output, false);
        }

        @Test
        void audit(
                @LocalServerPort int port,
                CapturedOutput output,
                @Autowired MembershipRows memberships,
                @Autowired JdbcClient jdbc) {
            checkAudit(port, output, memberships, jdbc);
        }

        @Test
        @DisplayName("NFR-11: local plain text at DEBUG keeps request data private")
        void plainText(@LocalServerPort int port, CapturedOutput output) {
            checkPrivacy(port, output, false);
        }
    }

    private void checkUpgrade(int port, CapturedOutput output, boolean structured) {
        var ticket = RealtimeClient.ticket(port, "test-" + UUID.randomUUID());
        var marker = UUID.randomUUID().toString();
        try (var socket = new RealtimeClient(port, ticket + "&canary=" + marker)) {
            socket.ready();
        }
        String route = structured ? "\"route\":\"/v1/realtime\"" : "route=/v1/realtime ";
        String status = structured ? "\"status\":101" : "status=101";
        await().until(() -> output.getAll().lines().anyMatch(line -> line.contains(route) && line.contains(status)));
        org.junit.jupiter.api.Assertions.assertFalse(
                output.getAll().contains(ticket) || output.getAll().contains(marker));
    }

    private void checkAudit(int port, CapturedOutput output, MembershipRows memberships, JdbcClient jdbc) {
        var r = new fixture.organizations.OrgRequests(port);
        var slug = fixture.organizations.OrgRequests.slug();
        var name = "PrivateName" + UUID.randomUUID();
        var description = "PrivateDescription" + UUID.randomUUID();
        for (int status : new int[] {201, 400, 409}) {
            var data = java.util.Map.of(
                    "slug", slug, "name", status == 400 ? name.repeat(4) : name, "description", description);
            fixture.organizations.OrgRequests.expect(r.send("POST", "/v1/orgs", data, UUID.randomUUID()), status);
        }
        assertThat(output.getAll()).doesNotContain(slug, name, description);
        memberships.put(r.org, r.user, OrganizationRole.OWNER, MembershipStatus.ACTIVE);
        var marker = "Private-Agent-" + UUID.randomUUID();
        var response = r.client
                .post()
                .uri(r.base + "/audit")
                .header("User-Agent", marker)
                .headers(h -> h.setBearerAuth(r.token))
                .retrieve()
                .toBodilessEntity();
        assertThat(response.getStatusCode().value()).isEqualTo(204);
        assertThat(jdbc.sql("select to_jsonb(a)::text from iam.security_audit_log a where org_id=?")
                        .param(r.org.value())
                        .query(String.class)
                        .single())
                .contains("MEMBER_LEFT")
                .doesNotContain(marker);
        assertThat(r.get("/v1/orgs/" + r.org.value() + "/audit-log").getBody())
                .contains("MEMBER_LEFT")
                .doesNotContain(marker);
        assertThat(output.getAll()).doesNotContain(marker);
    }

    private void checkPrivacy(int port, CapturedOutput output, boolean json) {
        int start = output.getAll().length();
        var user = "test-" + UUID.randomUUID();
        var group = "CANARY-GROUP-" + UUID.randomUUID();
        var text = "CANARY-TEXT-" + UUID.randomUUID();
        var email = "canary." + UUID.randomUUID() + "@example.test";
        var jwt = "eyJabc." + UUID.randomUUID() + ".signature";
        var token = "-test-" + UUID.randomUUID() + "-";
        var query = "private-" + UUID.randomUUID();
        var key = UUID.randomUUID().toString();
        var client = ProbeConfiguration.client(port)
                .mutate()
                .defaultHeaders(headers -> headers.setBearerAuth(user))
                .build();

        var id = client.get().uri("/v1/probe/whoami").retrieve().body(String.class);
        var requests = new RequestChecks(output, json, UUID.fromString(id));
        requests.check("GET", ProbeConfiguration.client(port).get().uri(LIMITED), 401, "UNMAPPED");
        var body = "{\"name\":\"" + group + "\",\"memberIds\":[]}";
        var malformed = "{\"text\":\"" + text + "\"";
        requests.check("POST", groupRequest(client, key, body), 400, GROUPS);
        requests.check(
                "POST",
                client.post().uri(MESSAGES).contentType(APPLICATION_JSON).body(malformed),
                400,
                MESSAGES);
        requests.check(
                "POST",
                client.post().uri(MESSAGES).contentType(APPLICATION_JSON).body(malformed + "a".repeat(70000)),
                413,
                "UNMAPPED");
        requests.check(
                "GET",
                client.get().uri("/v1/probe/fail").header("X-Probe-Failure", String.join(" ", text, group, email, jwt)),
                500,
                "/v1/probe/fail");
        requests.check(
                "GET",
                client.get().uri("/v1/" + query).headers(headers -> headers.setBearerAuth(jwt)),
                401,
                "UNMAPPED");
        requests.check("GET", client.get().uri("/v1/probe/forbidden"), 403, "/v1/probe/forbidden");
        requests.check(
                "GET",
                client.get().uri("/v1/probe/invitations/" + token + "?q=" + query),
                404,
                "/v1/probe/invitations/{token}");
        requests.check("GET", client.get().uri("/v1/invitations/" + token), 404, "/v1/invitations/{token}");
        requests.check(
                "POST",
                client.post().uri("/v1/invitations/" + token + "/accept"),
                404,
                "/v1/invitations/{token}/accept");
        requests.check("GET", client.get().uri("/v1/probe/dispatch"), 404, "UNMAPPED");
        requests.check(
                "GET", client.get().uri(CONVERSATION, ProbeConversations.ORG, UUID.randomUUID()), 404, CONVERSATION);
        requests.check("GET", client.get().uri(CONVERSATION, query, UUID.randomUUID()), 400, CONVERSATION);

        var valid = body.replace("[]", "[\"" + UUID.randomUUID() + "\"]");
        var createKey = UUID.randomUUID().toString();
        for (int i = 0; i < 2; i++) {
            var response = requests.check("POST", groupRequest(client, createKey, valid), 201, GROUPS);
            assertThat(response.getHeaders().containsHeader("Idempotent-Replayed"))
                    .isEqualTo(i == 1);
            assertThat(response.getBody().get("name").asString()).isEqualTo(group);
        }
        requests.check("POST", groupRequest(client, createKey, body), 422, GROUPS);
        for (int i = 0; i < 4; i++) {
            requests.check("GET", client.get().uri(LIMITED + "?q=" + query), i < 3 ? 200 : 429, LIMITED);
        }

        // Exercise the configured formatters separately from the request logger.
        var log = LoggerFactory.getLogger(LogPrivacyIT.class);
        assertThat(log.isDebugEnabled()).isEqualTo(!json);
        try (var ignored = MDC.putCloseable("route", "/test/" + token);
                var privateField = MDC.putCloseable("body", group)) {
            log.atLevel(json ? Level.INFO : Level.DEBUG)
                    .addKeyValue("header", text)
                    .log("Mask {} {}", email, jwt);
        }
        var logs = output.getAll().substring(start);
        assertThat(logs)
                .doesNotContain(
                        user.substring(5) + "@probe.test",
                        "Canary Name " + user.substring(5),
                        group,
                        text,
                        email,
                        jwt,
                        token,
                        query,
                        key,
                        createKey,
                        user,
                        "private exception message",
                        "private cause",
                        "private decoder message",
                        "private denial reason",
                        "private dispatch message",
                        "probe=one-time",
                        "MethodArgumentNotValidException",
                        "HttpMessageNotReadableException")
                .contains(
                        "Mask [email] [jwt]",
                        "/test/[secret]",
                        "java.lang.IllegalStateException",
                        "fixture.web.ProbeController.fail");
        assertThat(logs.lines().filter(line -> line.contains("Request completed")))
                .hasSize(21);
        assertThat(logs.lines().filter(line -> line.contains("Request failed"))).hasSize(1);
        assertThat(logs.lines().filter(line -> line.contains(ProbeConversations.ORG.toString())))
                .hasSize(1);
        if (json) {
            logs.lines()
                    .filter(line -> !line.isBlank())
                    .forEach(line -> assertThat(JSON.readTree(line).isObject()).isTrue());
        } else {
            assertThat(logs).contains(" DEBUG ").doesNotContain("\"@timestamp\"");
        }
    }

    private static RestClient.RequestBodySpec groupRequest(RestClient client, String key, String body) {
        return client.post()
                .uri(GROUPS)
                .header("Idempotency-Key", key)
                .contentType(APPLICATION_JSON)
                .body(body);
    }

    private record RequestChecks(CapturedOutput output, boolean json, UUID userId) {
        ResponseEntity<JsonNode> check(
                String method, RestClient.RequestHeadersSpec<?> request, int status, String route) {
            var trace = UUID.randomUUID().toString().replace("-", "");
            var response = request.header("traceparent", "00-" + trace + "-00f067aa0ba902b7-01")
                    .retrieve()
                    .toEntity(JsonNode.class);
            assertThat(response.getStatusCode().value()).isEqualTo(status);
            if (status >= 400) {
                assertThat(response.getBody().get("traceId").asString()).isEqualTo(trace);
            }
            // The client may receive a committed response before the filter unwinds.
            await().pollDelay(Duration.ZERO).until(() -> output.getAll()
                    .lines()
                    .anyMatch(line -> line.contains(trace) && line.contains("Request completed")));
            var lines =
                    output.getAll().lines().filter(line -> line.contains(trace)).toList();
            assertThat(lines).hasSize(status == 500 ? 2 : 1);
            if (status == 500) {
                assertThat(lines.stream().filter(line -> line.contains("ERROR")))
                        .singleElement()
                        .asString()
                        .contains("Request failed");
            }
            var summaries = lines.stream()
                    .filter(line -> line.contains("Request completed"))
                    .toList();
            assertThat(summaries).hasSize(1);
            var line = summaries.getFirst();
            if (route.equals("UNMAPPED") || route.equals("/v1/invitations/{token}")) {
                assertThat(line).doesNotContain("userId", userId.toString());
            } else if (json) {
                assertThat(JSON.readTree(line).get("userId").asString()).isEqualTo(userId.toString());
            } else {
                assertThat(line).contains("userId=" + userId);
            }
            if (json) {
                var entry = JSON.readTree(line);
                assertThat(entry.has("@timestamp")).isTrue();
                assertThat(entry.get("logger_name").asString()).isEqualTo(RequestLogFilter.class.getName());
                assertThat(entry.get("level").asString()).isEqualTo("INFO");
                assertThat(entry.get("method").asString()).isEqualTo(method);
                assertThat(entry.get("route").asString()).isEqualTo(route);
                assertThat(entry.get("status").asInt()).isEqualTo(status);
                assertThat(entry.get("durationMs").asLong()).isNotNegative();
                assertThat(entry.get("traceId").asString()).isEqualTo(trace);
                assertThat(entry.get("spanId").asString()).matches("[0-9a-f]{16}");
            } else {
                assertThat(line)
                        .contains(
                                " INFO ", "method=" + method, "route=" + route, "status=" + status, "traceId=" + trace)
                        .containsPattern("spanId=[0-9a-f]{16}")
                        .containsPattern("durationMs=[0-9]+");
            }
            return response;
        }
    }
}
