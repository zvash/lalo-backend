package com.lalo;

import static com.lalo.ChatFlow.*;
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
class GroupFlowIT {
    @DynamicPropertySource
    static void keycloak(DynamicPropertyRegistry registry) {
        DevKeycloak.registerUserRealm(registry);
    }

    @Test
    @DisplayName("F4 and F5 with verified accounts and invitation links")
    void groups(@LocalServerPort int port, @Autowired Mailbox mailbox) throws Exception {
        var client = ProbeConfiguration.client(port);
        var owner = token("olivia@acme.test");
        var organization = call(
                client,
                owner,
                HttpMethod.POST,
                "/v1/orgs",
                Map.of("name", "Acme Design", "slug", "acme-design"),
                true,
                201);
        var base = "/v1/orgs/" + organization.get("id").asString();
        var tokens = new java.util.HashMap<String, String>();
        var ids = new java.util.HashMap<String, String>();
        for (var user : List.of("sara", "mehmet", "ines", "ahmed")) {
            var email = user + "@acme.test";
            var role = user.equals("ahmed") ? "ADMIN" : "MEMBER";
            var invitation = call(
                    client,
                    owner,
                    HttpMethod.POST,
                    base + "/invitations",
                    Map.of("emails", List.of(email), "role", role),
                    true,
                    200);
            var auth = token(email);
            accept(client, mailbox, invitation.at("/items/0"), email, auth, role);
            tokens.put(user, auth);
            ids.put(
                    user,
                    call(client, auth, HttpMethod.GET, "/v1/me", null, false, 200)
                            .get("userId")
                            .asString());
        }
        var sara = tokens.get("sara");
        var mehmet = tokens.get("mehmet");
        var ines = tokens.get("ines");
        var ahmed = tokens.get("ahmed");
        var list = base + "/conversations";
        // F4.1–2 GRP-01, GRP-12
        var initial = List.of(ids.get("mehmet"), ids.get("ines"));
        var view = call(
                client,
                sara,
                HttpMethod.POST,
                list + "/groups",
                Map.of("name", "Release team", "memberIds", initial),
                true,
                201);
        var url = list + "/" + view.get("id").asString();
        var messages = url + "/messages?afterSeq=0";
        var history = call(client, sara, HttpMethod.GET, messages, null, false, 200);
        assertThat(history.at("/items/0/system/type").asString()).isEqualTo("groupCreated");
        assertThat(history.at("/items/0/seq").asInt()).isOne();
        assertThat(history.at("/items/0/system/actorId").asString()).isEqualTo(ids.get("sara"));
        assertThat(history.at("/items/0/system/userIds")
                        .valueStream()
                        .map(n -> n.asString())
                        .toList())
                .containsExactlyInAnyOrderElementsOf(initial);
        assertThat(history.get("people").size()).isEqualTo(3);
        for (var person : history.get("people"))
            assertThat(person.get("displayName").stringValue()).isNotBlank();
        // F4.3 GRP-12
        for (var user : List.of(mehmet, ines)) {
            var row = call(client, user, HttpMethod.GET, list, null, false, 200).at("/items/0");
            assertThat(row.get("id")).isEqualTo(view.get("id"));
            assertThat(row.get("unreadCount").asInt()).isOne();
        }
        // F4.4 CHT-03
        var posted = call(
                client,
                sara,
                HttpMethod.POST,
                url + "/messages",
                Map.of("text", "Kick-off at 10:00", "clientMessageId", UUID.randomUUID()),
                false,
                201);
        for (var user : List.of(mehmet, ines))
            assertThat(call(client, user, HttpMethod.GET, messages, null, false, 200)
                            .at("/items/1"))
                    .isEqualTo(posted);
        // F4.5–7 GRP-05, GRP-06
        var added = call(
                client,
                mehmet,
                HttpMethod.POST,
                url + "/members",
                Map.of("userIds", List.of(ids.get("ahmed"))),
                true,
                200);
        assertThat(added.at("/added/0").asString()).isEqualTo(ids.get("ahmed"));
        assertThat(added.get("memberCount").asInt()).isEqualTo(4);
        var page = call(client, ahmed, HttpMethod.GET, messages, null, false, 200);
        assertThat(page.at("/items/1")).isEqualTo(posted);
        assertThat(page.at("/items/2/system/type").asString()).isEqualTo("membersAdded");
        assertThat(page.at("/items/2/system/actorId").asString()).isEqualTo(ids.get("mehmet"));
        assertThat(call(client, ahmed, HttpMethod.GET, url, null, false, 200)
                        .get("unreadCount")
                        .asInt())
                .isOne();
        // F5.1–3 GRP-07, GRP-08, GRP-11
        call(client, sara, HttpMethod.DELETE, url + "/members/" + ids.get("ines"), null, false, 204);
        assertThat(call(client, ines, HttpMethod.GET, url, null, false, 404)
                        .get("code")
                        .asString())
                .isEqualTo("CONVERSATION_NOT_FOUND");
        assertThat(call(client, ines, HttpMethod.GET, list, null, false, 200)
                        .get("items")
                        .size())
                .isZero();
        assertThat(call(
                                client,
                                mehmet,
                                HttpMethod.POST,
                                url + "/members",
                                Map.of("userIds", List.of(ids.get("ines"))),
                                true,
                                403)
                        .get("code")
                        .asString())
                .isEqualTo("REMOVED_BY_CREATOR");
        // F5.4–5 GRP-10
        call(client, sara, HttpMethod.POST, url + "/leave", null, false, 204);
        var end = call(client, mehmet, HttpMethod.GET, messages, null, false, 200);
        assertThat(end.get("items").size()).isEqualTo(6);
        assertThat(end.at("/items/3/system/type").asString()).isEqualTo("memberRemoved");
        assertThat(end.at("/items/4/system/type").asString()).isEqualTo("memberLeft");
        assertThat(end.at("/items/4/system/actorId").asString()).isEqualTo(ids.get("sara"));
        assertThat(end.at("/items/5/system/type").asString()).isEqualTo("creatorChanged");
        assertThat(end.at("/items/5/system/userIds/0").asString()).isEqualTo(ids.get("mehmet"));
        var finalView = call(client, mehmet, HttpMethod.GET, url, null, false, 200);
        assertThat(finalView.get("creatorId").asString()).isEqualTo(ids.get("mehmet"));
        assertThat(finalView.get("memberCount").asInt()).isEqualTo(2);
        call(client, sara, HttpMethod.GET, url, null, false, 404);
    }
}
