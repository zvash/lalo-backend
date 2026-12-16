package com.lalo;

import static fixture.organizations.OrgRequests.expect;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import fixture.keycloak.DevKeycloak;
import fixture.mail.MailTestConfiguration;
import fixture.mail.Mailbox;
import fixture.web.ProbeConfiguration;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.JsonNode;

@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "lalo.events.resubmission.cron=-")
@Import({
    IsolatedPostgresTestConfiguration.class,
    ValkeyTestConfiguration.class,
    MailTestConfiguration.Relay.class,
    MailTestConfiguration.Smtp.class
})
@DirtiesContext
class DirectMessageFlowIT {
    @DynamicPropertySource
    static void keycloak(DynamicPropertyRegistry registry) {
        DevKeycloak.registerUserRealm(registry);
    }

    @Test
    @DisplayName("F3 steps 1–5 (CHT-01), F3 step 6 (CHT-11): Ines reads the DM and her unread count is 0")
    void directMessages(@LocalServerPort int port, @Autowired Mailbox mailbox) throws Exception {
        var client = ProbeConfiguration.client(port);
        var olivia = token("olivia@acme.test");
        var mehmet = token("mehmet@acme.test");
        var ines = token("ines@acme.test");
        var organization = call(
                client,
                olivia,
                HttpMethod.POST,
                "/v1/orgs",
                Map.of("name", "Acme Design", "slug", "acme-design"),
                true,
                201);
        var base = "/v1/orgs/" + organization.get("id").asString();
        var invitations = call(
                client,
                olivia,
                HttpMethod.POST,
                base + "/invitations",
                Map.of("emails", List.of("mehmet@acme.test", "ines@acme.test"), "role", "MEMBER"),
                true,
                200);
        accept(client, mailbox, invitations.at("/items/0"), "mehmet@acme.test", mehmet);
        accept(client, mailbox, invitations.at("/items/1"), "ines@acme.test", ines);

        var inesProfile = call(client, ines, HttpMethod.GET, "/v1/me", null, false, 200);
        var inesId = inesProfile.get("userId").asString();
        var mehmetProfile = call(client, mehmet, HttpMethod.GET, "/v1/me", null, false, 200);
        var members = call(client, mehmet, HttpMethod.GET, base + "/members?status=ACTIVE", null, false, 200);
        var listedInes = members.get("items")
                .valueStream()
                .filter(member -> member.get("displayName").equals(inesProfile.get("displayName")))
                .findFirst()
                .orElseThrow();
        assertThat(listedInes.get("userId").asString()).isEqualTo(inesId);

        var open = base + "/conversations/direct";
        var conversation = call(
                client,
                mehmet,
                HttpMethod.POST,
                open,
                Map.of("userId", listedInes.get("userId").asString()),
                false,
                201);
        var id = conversation.get("id");
        assertThat(call(client, mehmet, HttpMethod.POST, open, Map.of("userId", inesId), false, 200)
                        .get("id"))
                .isEqualTo(id);
        assertThat(call(
                                client,
                                ines,
                                HttpMethod.POST,
                                open,
                                Map.of("userId", mehmetProfile.get("userId").asString()),
                                false,
                                200)
                        .get("id"))
                .isEqualTo(id);

        var messages = base + "/conversations/" + id.asString() + "/messages";
        var first = Map.of("clientMessageId", UUID.randomUUID(), "text", "Welcome to the team!");
        JsonNode posted;
        try (var socket =
                new fixture.realtime.RealtimeClient(port, fixture.realtime.RealtimeClient.ticket(port, ines))) {
            socket.ready();
            posted = call(client, mehmet, HttpMethod.POST, messages, first, false, 201);
            var push = socket.next("message.created").at("/data/message");
            assertThat(push.get("id")).isEqualTo(posted.get("id"));
            assertThat(push.get("seq")).isEqualTo(posted.get("seq"));
        }
        assertThat(posted.get("seq").asLong()).isEqualTo(1);
        assertThat(posted.get("text").asString()).isEqualTo("Welcome to the team!");
        assertThat(call(client, mehmet, HttpMethod.POST, messages, first, false, 200))
                .isEqualTo(posted);

        for (var participant : List.of(mehmet, ines)) {
            var history = call(client, participant, HttpMethod.GET, messages, null, false, 200);
            assertThat(history.get("items").valueStream().toList()).containsExactly(posted);
        }

        var list = base + "/conversations";
        var mine = call(client, mehmet, HttpMethod.GET, list, null, false, 200);
        var item = call(client, ines, HttpMethod.GET, list, null, false, 200).at("/items/0");
        assertThat(item.get("id")).isEqualTo(id);
        assertThat(item.get("unreadCount").asLong()).isOne();
        var read = call(
                client,
                ines,
                HttpMethod.PUT,
                list + "/" + id.asString() + "/read",
                Map.of("lastReadSeq", item.get("lastSeq").asLong()),
                false,
                200);
        assertThat(read.get("unreadCount").asLong()).isZero();
        assertThat(call(client, ines, HttpMethod.GET, list, null, false, 200).at("/items/0"))
                .isEqualTo(read);
        assertThat(call(client, mehmet, HttpMethod.GET, list, null, false, 200)).isEqualTo(mine);
        var reply = call(
                client,
                ines,
                HttpMethod.POST,
                messages,
                Map.of("clientMessageId", UUID.randomUUID(), "text", "Thank you!"),
                false,
                201);
        assertThat(reply.get("seq").asLong()).isEqualTo(2);
        var history = call(client, mehmet, HttpMethod.GET, messages, null, false, 200);
        assertThat(history.get("items").valueStream().toList()).containsExactly(reply, posted);
    }

    private static String token(String address) throws Exception {
        return DevKeycloak.passwordGrant(address, "Local-dev-pass-1", 200)
                .get("access_token")
                .asString();
    }

    private static void accept(RestClient client, Mailbox mailbox, JsonNode invitation, String address, String guest) {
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
                .isEqualTo("MEMBER");
    }

    private static JsonNode call(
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
