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
        properties = {"comms.events.resubmission.cron=-", "comms.search.indexing.enabled=true"})
@Import({
    OpenSearchTestConfiguration.class,
    IsolatedPostgresTestConfiguration.class,
    ValkeyTestConfiguration.class,
    MailTestConfiguration.Relay.class,
    MailTestConfiguration.Smtp.class
})
@DirtiesContext
class SearchFlowIT {
    @DynamicPropertySource
    static void keycloak(DynamicPropertyRegistry registry) {
        DevKeycloak.registerUserRealm(registry);
    }

    private org.springframework.web.client.RestClient client;
    private String base;
    private String organization;

    private JsonNode get(String token, String path) {
        return call(client, token, HttpMethod.GET, base + path, null, false, 200);
    }

    private JsonNode post(String token, String path, Object body, boolean key) {
        return call(client, token, HttpMethod.POST, base + path, body, key, 201);
    }

    private String org(String owner, String slug) {
        organization = "/v1/orgs/"
                + call(client, owner, HttpMethod.POST, "/v1/orgs", Map.of("name", "Test", "slug", slug), true, 201)
                        .get("id")
                        .asString();
        return "/v1/workspaces/"
                + call(client, owner, HttpMethod.GET, "/v1/me/workspaces", null, false, 200)
                        .valueStream()
                        .filter(row -> organization.equals(
                                "/v1/orgs/" + row.get("orgId").asString()))
                        .findFirst()
                        .orElseThrow()
                        .get("workspaceId")
                        .asString();
    }

    private void invite(Mailbox mail, String owner, String address, String guest, String username) {
        var invitation = call(
                client,
                owner,
                HttpMethod.POST,
                organization + "/invitations",
                Map.of("emails", List.of(address), "role", "MEMBER"),
                true,
                200);
        accept(client, mail, invitation.at("/items/0"), address, guest, "MEMBER");
        call(client, guest, HttpMethod.PATCH, base + "/members/me", Map.of("username", username), false, 200);
    }

    private JsonNode waitFor(String token, String path, int count) {
        return org.awaitility.Awaitility.await()
                .atMost(java.time.Duration.ofSeconds(8))
                .pollInterval(java.time.Duration.ofMillis(500))
                .until(() -> get(token, path).path("items"), items -> items.size() == count);
    }

    private String send(String token, String id) {
        return post(
                        token,
                        "/conversations/" + id + "/messages",
                        Map.of("clientMessageId", UUID.randomUUID(), "text", "Check the release plan"),
                        false)
                .path("id")
                .asString();
    }

    private String dm(String token, String user) {
        return post(token, "/conversations/direct", Map.of("userId", user), false)
                .path("id")
                .asString();
    }

    @DisplayName("F2.6 ORG-07 A new member appears with role-based email")
    private void f2(String owner, String member) {
        assertThat(waitFor(member, "/search/members?q=ine", 1).get(0).has("email"))
                .isFalse();
        assertThat(get(owner, "/search/members?q=ine").at("/items/0/email").isString())
                .isTrue();
    }

    @Test
    @DisplayName("F2.6 F3.1 F6 F7.6 SRC-02 SRC-04 SRC-09 Search and open a visible message")
    void f6(@LocalServerPort int port, @Autowired Mailbox mail) throws Exception {
        client = ProbeConfiguration.client(port);
        var owner = token("olivia@acme.test");
        var member = token("mehmet@acme.test");
        var guest = token("ines@acme.test");
        var third = token("sara@acme.test");
        var other = token("gus@globex.test");
        base = org(owner, "acme-design");
        invite(mail, owner, "mehmet@acme.test", member, "mehmet");
        invite(mail, owner, "ines@acme.test", guest, "ines");
        invite(mail, owner, "sara@acme.test", third, "sara");
        f2(owner, member);
        var id = get(member, "/search/members?q=Ines").at("/items/0/userId").asString();
        var direct = dm(member, id);
        var group = post(member, "/conversations/groups", Map.of("name", "Team", "memberIds", List.of(id)), true)
                .path("id")
                .asString();
        var expected = java.util.Set.of(send(guest, direct), send(guest, group));
        send(member, group);
        send(guest, dm(third, id));
        var first = base;
        base = org(other, "globex");
        invite(mail, other, "ines@acme.test", guest, "ines");
        send(guest, dm(other, id));
        base = first;
        var hits = waitFor(member, "/search/messages?q=\"release plan\" from:@ines after:2026-11-01", 2);
        var actual = new java.util.HashSet<String>();
        for (var hit : hits) {
            actual.add(hit.path("messageId").asString());
            assertThat(hit.path("senderId").asString()).isEqualTo(id);
            assertThat(hit.path("snippet").values())
                    .anyMatch(p -> p.path("match").asBoolean());
        }
        assertThat(actual).isEqualTo(expected);
        var hit = hits.get(0);
        assertThat(get(
                                member,
                                "/conversations/" + hit.path("conversationId").asString() + "/messages?afterSeq="
                                        + (hit.path("seq").asLong() - 1))
                        .at("/items/0/id")
                        .asString())
                .isEqualTo(hit.path("messageId").asString());
        var removed = waitFor(member, "/search/members?q=sara", 1)
                .get(0)
                .path("userId")
                .asString();
        call(client, owner, HttpMethod.DELETE, base + "/members/" + removed, null, false, 204);
        assertThat(get(member, "/search/members?q=sara").path("items").size()).isZero();
    }
}
