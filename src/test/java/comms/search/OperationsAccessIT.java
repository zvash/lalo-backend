package comms.search;

import static org.assertj.core.api.Assertions.assertThat;

import comms.IsolatedPostgresTestConfiguration;
import comms.ValkeyTestConfiguration;
import fixture.keycloak.DevKeycloak;
import fixture.web.ProbeConfiguration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Real tokens of both realms. IndexRebuildIT covers forged and incomplete operator tokens. */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Import({IsolatedPostgresTestConfiguration.class, ValkeyTestConfiguration.class})
@DirtiesContext
class OperationsAccessIT {
    private static final String PASSWORD = "Local-dev-pass-1";
    private static final String INDEXES = "/ops/v1/search/indexes";
    private RestClient client;

    @DynamicPropertySource
    static void keycloak(DynamicPropertyRegistry registry) {
        DevKeycloak.registerUserRealm(registry);
        registry.add("comms.ops.issuer-uri", () -> DevKeycloak.baseUrl() + "/realms/comms-ops");
        registry.add(
                "comms.ops.jwk-set-uri",
                () -> DevKeycloak.baseUrl() + "/realms/comms-ops/protocol/openid-connect/certs");
    }

    @BeforeEach
    void setup(@LocalServerPort int port) {
        client = ProbeConfiguration.client(port);
    }

    private static String token(String realm, String email) throws Exception {
        return DevKeycloak.passwordGrant(realm, email, PASSWORD, "openid", 200)
                .get("access_token")
                .asString();
    }

    private ResponseEntity<String> call(HttpMethod method, String path, String token) {
        return client.method(method)
                .uri(path)
                .headers(headers -> {
                    if (token != null) headers.setBearerAuth(token);
                })
                .retrieve()
                .toEntity(String.class);
    }

    private static JsonNode problem(ResponseEntity<String> reply, int status) {
        assertThat(reply.getStatusCode().value()).as(reply.getBody()).isEqualTo(status);
        return new JsonMapper().readTree(reply.getBody());
    }

    @Test
    @DisplayName("TRD 12.1: /ops/v1 rejects tokens of realm comms and requests without a token")
    void rejectsEndUsers() throws Exception {
        for (var token : new String[] {null, token("comms", "olivia@acme.test")}) {
            for (var path : new String[] {INDEXES, "/ops/v1/unknown", "/ops"}) {
                assertThat(problem(call(HttpMethod.GET, path, token), 401)
                                .get("code")
                                .asString())
                        .isEqualTo("UNAUTHENTICATED");
            }
            problem(call(HttpMethod.POST, INDEXES + "/messages/rebuild", token), 401);
        }
    }

    @Test
    @DisplayName("TRD 9.2: the operator sees both indexes and gets 503 while OpenSearch is down")
    void operator() throws Exception {
        var token = token("comms-ops", "operator@app.test");
        var list = problem(call(HttpMethod.GET, INDEXES, token), 200).get("items");
        assertThat(list).hasSize(2);
        assertThat(list.at("/0/index").asString()).isEqualTo("members");
        assertThat(list.at("/1/alias").asString()).isEqualTo("comms-messages");
        assertThat(problem(call(HttpMethod.POST, INDEXES + "/messages/rebuild", token), 503)
                        .get("code")
                        .asString())
                .isEqualTo("SEARCH_UNAVAILABLE");
        assertThat(problem(call(HttpMethod.GET, INDEXES, token), 200)
                        .at("/items/1/status")
                        .asString())
                .isEqualTo("IDLE");
        problem(call(HttpMethod.GET, "/v1/me", token), 401);
    }
}
