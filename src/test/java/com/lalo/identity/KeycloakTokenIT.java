package com.lalo.identity;

import static org.assertj.core.api.Assertions.assertThat;

import com.lalo.IsolatedPostgresTestConfiguration;
import fixture.keycloak.DevKeycloak;
import fixture.web.ProbeConfiguration;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.http.ResponseEntity;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"lalo.api.problem-type-base=https://docs.lalo.example/errors/", "lalo.events.resubmission.cron=-"
        })
@Import(IsolatedPostgresTestConfiguration.class)
@DirtiesContext // Release the database pool after this dedicated Keycloak context.
class KeycloakTokenIT {
    private static final String PASSWORD = "Local-dev-pass-1";
    private static final JsonMapper JSON = new JsonMapper();
    private RestClient client;

    @DynamicPropertySource
    static void keycloak(DynamicPropertyRegistry registry) {
        DevKeycloak.CONTAINER.start();
        String issuer = DevKeycloak.baseUrl() + "/realms/lalo";
        registry.add("spring.security.oauth2.resourceserver.jwt.issuer-uri", () -> issuer);
        registry.add(
                "spring.security.oauth2.resourceserver.jwt.jwk-set-uri",
                () -> issuer + "/protocol/openid-connect/certs");
    }

    @BeforeEach
    void setup(@LocalServerPort int port) {
        client = ProbeConfiguration.client(port);
    }

    @Test
    @DisplayName("USR-01: make token USER=mehmet plus GET /v1/me returns a stable profile")
    void stableProfile() throws Exception {
        String token = token("lalo", "mehmet@acme.test");
        var first = profile(token);
        assertThat(first.get("fullName").asString()).isEqualTo("Mehmet Local");
        var id = UUID.fromString(first.get("userId").asString());
        assertThat(profile(token).get("userId").asString()).isEqualTo(id.toString());
    }

    @Test
    void rejectsOperatorToken() throws Exception {
        var response = get(token("lalo-ops", "operator@lalo.test"));
        assertThat(response.getStatusCode().value()).isEqualTo(401);
        assertThat(JSON.readTree(response.getBody()).get("code").asString()).isEqualTo("UNAUTHENTICATED");
    }

    @Test
    @DisplayName("USR-05: a lower-case login finds the mixed-case email in the dev realm")
    void mixedCaseEmail() throws Exception {
        String email = "gus@globex.test";
        assertThat(profile(token("lalo", email)).get("email").asString()).isEqualToIgnoringCase(email);
    }

    private static String token(String realm, String email) throws Exception {
        return DevKeycloak.passwordGrant(realm, email, PASSWORD, "openid", 200)
                .get("access_token")
                .asString();
    }

    private JsonNode profile(String token) {
        var response = get(token);
        assertThat(response.getStatusCode().value()).isEqualTo(200);
        return JSON.readTree(response.getBody());
    }

    private ResponseEntity<String> get(String token) {
        return client.get()
                .uri("/v1/me")
                .headers(h -> h.setBearerAuth(token))
                .retrieve()
                .toEntity(String.class);
    }
}
