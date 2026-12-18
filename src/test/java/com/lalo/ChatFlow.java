package com.lalo;

import static fixture.organizations.OrgRequests.expect;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import fixture.keycloak.DevKeycloak;
import fixture.mail.Mailbox;
import java.time.Duration;
import java.util.Optional;
import java.util.UUID;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.JsonNode;

final class ChatFlow {
    private ChatFlow() {}

    static String token(String address) throws Exception {
        return DevKeycloak.passwordGrant(address, "Local-dev-pass-1", 200)
                .get("access_token")
                .asString();
    }

    static void accept(
            RestClient client, Mailbox mailbox, JsonNode invitation, String address, String guest, String role) {
        assertThat(invitation.get("result").asString()).isEqualTo("INVITED");
        var prefix = "invitation." + invitation.get("invitationId").asString() + ".1.";
        var message = await().atMost(Duration.ofSeconds(30))
                .until(
                        () -> mailbox.messages(address).stream()
                                .filter(mail ->
                                        mail.path("MessageID").asString().startsWith(prefix))
                                .findFirst(),
                        Optional::isPresent)
                .orElseThrow();
        var route = "/v1/invitations/" + Mailbox.tokenIn(message) + "/accept";
        assertThat(call(client, guest, HttpMethod.POST, route, null, false, 200)
                        .get("role")
                        .asString())
                .isEqualTo(role);
    }

    static JsonNode call(
            RestClient client,
            String token,
            HttpMethod method,
            String route,
            Object body,
            boolean idempotent,
            int status) {
        var request = client.method(method).uri(route).headers(headers -> headers.setBearerAuth(token));
        if (idempotent) request.header("Idempotency-Key", UUID.randomUUID().toString());
        if (body != null) request.contentType(MediaType.APPLICATION_JSON).body(body);
        return expect(request.retrieve().toEntity(String.class), status);
    }
}
