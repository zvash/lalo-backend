package comms;

import static comms.ChatFlow.*;
import static org.assertj.core.api.Assertions.assertThat;

import fixture.keycloak.DevKeycloak;
import fixture.mail.MailTestConfiguration;
import fixture.mail.Mailbox;
import fixture.web.ProbeConfiguration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpMethod;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import tools.jackson.databind.JsonNode;

@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "comms.events.resubmission.cron=-")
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
        accept(client, mailbox, invitations.at("/items/0"), "mehmet@acme.test", mehmet, "MEMBER");
        accept(client, mailbox, invitations.at("/items/1"), "ines@acme.test", ines, "MEMBER");

        var inesProfile = call(client, ines, HttpMethod.GET, "/v1/me", null, false, 200);
        var inesId = inesProfile.get("userId").asString();
        var mehmetProfile = call(client, mehmet, HttpMethod.GET, "/v1/me", null, false, 200);
        base = "/v1/workspaces/"
                + call(client, mehmet, HttpMethod.GET, "/v1/me/workspaces", null, false, 200)
                        .valueStream()
                        .filter(row -> row.get("slug").asString().equals("acme-design"))
                        .findFirst()
                        .orElseThrow()
                        .get("workspaceId")
                        .asString();
        var members = call(client, mehmet, HttpMethod.GET, base + "/members?status=ACTIVE", null, false, 200);
        var listedInes = members.get("items")
                .valueStream()
                .filter(member -> member.get("userId").asString().equals(inesId))
                .findFirst()
                .orElseThrow();
        assertThat(listedInes.get("username").asString()).isNotBlank();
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
}
