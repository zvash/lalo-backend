package com.lalo;

import static fixture.organizations.OrgRequests.expect;
import static org.assertj.core.api.Assertions.assertThat;

import fixture.keycloak.DevKeycloak;
import fixture.mail.*;
import fixture.web.ProbeConfiguration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.JsonNode;

@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"lalo.api.problem-type-base=https://docs.lalo.example/errors/", "lalo.events.resubmission.cron=-"
        })
@Import({
    IsolatedPostgresTestConfiguration.class,
    com.lalo.ValkeyTestConfiguration.class,
    MailTestConfiguration.Relay.class,
    InvitationFlowIT.Smtp.class
})
@DirtiesContext // Release the database pool after this dedicated Keycloak context.
class InvitationFlowIT {
    private static final String PASSWORD = "Local-dev-pass-1";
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

    private static String token(String realm, String email) throws Exception {
        return DevKeycloak.passwordGrant(realm, email, PASSWORD, "openid", 200)
                .get("access_token")
                .asString();
    }

    @org.springframework.boot.test.context.TestConfiguration(proxyBeanMethods = false)
    static class Smtp {
        @org.springframework.context.annotation.Bean
        org.springframework.test.context.DynamicPropertyRegistrar smtpProperties(Mailbox mailbox) {
            return registry -> {
                registry.add("spring.mail.host", mailbox::getHost);
                registry.add("spring.mail.port", () -> mailbox.getMappedPort(1025));
            };
        }
    }

    JsonNode post(String token, String route, Object payload, int status) {
        var request = client.post().uri(route).headers(h -> h.setBearerAuth(token));
        if (payload != null)
            request.header("Idempotency-Key", UUID.randomUUID().toString())
                    .contentType(org.springframework.http.MediaType.APPLICATION_JSON)
                    .body(payload);
        return expect(request.retrieve().toEntity(String.class), status);
    }

    JsonNode read(String token, String route) {
        return expect(
                client.get()
                        .uri(route)
                        .headers(h -> h.setBearerAuth(token))
                        .retrieve()
                        .toEntity(String.class),
                200);
    }

    @Test
    @DisplayName("F2: Olivia invites Ines, who previews the email link and joins Acme Design")
    void invitation(@org.springframework.beans.factory.annotation.Autowired Mailbox mailbox) throws Exception {
        var olivia = token("lalo", "olivia@acme.test");
        var display = read(olivia, "/v1/me").path("displayName").asString();
        var orgId = post(olivia, "/v1/orgs", Map.of("name", "Acme Design", "slug", "acme-design"), 201)
                .get("id")
                .asString();
        var base = "/v1/orgs/" + orgId;
        String address = "ines@acme.test";
        var result = post(olivia, base + "/invitations", Map.of("emails", List.of(address), "role", "MEMBER"), 200)
                .at("/items/0");
        assertThat(result.get("result").asString()).isEqualTo("INVITED");
        var prefix = "invitation." + result.get("invitationId").asString() + ".1.";
        var message = org.awaitility.Awaitility.await()
                .atMost(java.time.Duration.ofSeconds(30))
                .until(
                        () -> mailbox.messages(address).stream()
                                .filter(m -> m.path("MessageID").asString().startsWith(prefix))
                                .findFirst(),
                        Optional::isPresent)
                .orElseThrow();
        assertThat(message.path("Subject").asString()).isEqualTo("Join Acme Design on Lalo");
        assertThat(message.at("/To/0/Address").asString()).isEqualTo(address);
        var path = "/v1/invitations/" + Mailbox.tokenIn(message);
        var preview = expect(client.get().uri(path).retrieve().toEntity(String.class), 200);
        assertThat(preview.get("organizationName").asString()).isEqualTo("Acme Design");
        assertThat(preview.get("inviterName").asString()).isEqualTo(display);
        assertThat(preview.get("expiresAt")).isEqualTo(result.get("expiresAt"));
        var ines = token("lalo", address);
        assertThat(post(ines, path + "/accept", null, 200).get("role").asString())
                .isEqualTo("MEMBER");
        assertThat(read(ines, "/v1/orgs").at("/items/0/id").asString()).isEqualTo(orgId);
        var details = read(olivia, base + "/members")
                .get("items")
                .valueStream()
                .map(m -> m.get("details"))
                .filter(d -> d.get("email").asString().equals(address))
                .findFirst()
                .orElseThrow();
        assertThat(details.get("status").asString()).isEqualTo("ACTIVE");
        assertThat(details.get("role").asString()).isEqualTo("MEMBER");
    }
}
