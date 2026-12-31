package comms.realtime;

import static fixture.organizations.OrgRequests.expect;
import static org.assertj.core.api.Assertions.assertThat;

import comms.identity.spi.*;
import fixture.identity.AccessWebTest;
import fixture.organizations.OrgRequests;
import fixture.realtime.RealtimeClient;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import tools.jackson.databind.JsonNode;

@AccessWebTest
@org.springframework.context.annotation.Import(fixture.organizations.InvitationRows.class)
@org.junit.jupiter.api.DisplayName("ORG-07 ORG-19 organization identity")
class OrganizationIdentityIT {
    @LocalServerPort
    int port;

    private String group;

    private RealtimeClient open(OrgRequests user) {
        var client = new RealtimeClient(port, RealtimeClient.ticket(port, user.token));
        client.ready();
        return client;
    }

    private JsonNode scan(JsonNode node) {
        assertThat(node.toString()).doesNotContain("FullCanary", "DisplayCanary", "fullName", "displayName");
        return node;
    }

    @Test
    void identity(@Autowired fixture.organizations.InvitationRows offers) throws Exception {
        var a = new OrgRequests(port);
        var b = new OrgRequests(port);
        var c = new OrgRequests(port);
        for (var user : List.of(a, b, c)) {
            expect(
                    user.patch(
                            "/v1/me",
                            Map.of(
                                    "fullName",
                                    "FullCanary" + user.user.value(),
                                    "displayName",
                                    "DisplayCanary" + user.user.value())),
                    200);
            assertThat(expect(user.get("/v1/me"), 200).toString()).contains("DisplayCanary", "FullCanary");
        }
        var created = scan(expect(
                a.send(
                        "POST",
                        "/v1/orgs",
                        Map.of("slug", OrgRequests.slug(), "name", "Company", "username", "owner"),
                        UUID.randomUUID()),
                201));
        var org = new comms.shared.WorkspaceId(UUID.fromString(created.get("id").asString()));
        var base = "/v1/workspaces/" + org.value();
        for (var user : List.of(b, c)) {
            var id = offers.create(
                    fixture.organizations.MembershipRows.organization(org),
                    a.user,
                    user.token.substring(5) + "@probe.test",
                    "MEMBER");
            var path = offers.path(fixture.organizations.MembershipRows.organization(org), id);
            assertThat(expect(user.get(path), 200).get("inviterName").asString())
                    .startsWith("DisplayCanary");
            scan(expect(
                    user.send("POST", path + "/accept", Map.of("username", user == b ? "second" : "third"), null),
                    200));
        }
        scan(expect(a.get("/v1/orgs/" + org.value()), 200));
        scan(expect(a.patch("/v1/orgs/" + org.value(), Map.of("name", "Edited")), 200));
        scan(expect(b.patch(base + "/members/me", Map.of("nickname", "Second")), 200));
        for (var user : List.of(a, b)) scan(expect(user.get(base + "/members"), 200));
        scan(expect(a.role(base, c.user, "ADMIN"), 200));
        try (var x = open(a);
                var y = open(b)) {
            var conversations = base + "/conversations";
            String dm = conversations + "/"
                    + scan(expect(
                                    a.send("POST", conversations + "/direct", Map.of("userId", b.user.value()), null),
                                    201))
                            .get("id")
                            .asString();
            for (var client : List.of(x, y)) scan(client.next("conversation.created"));
            scan(expect(a.get(dm), 200));
            scan(expect(a.get(conversations), 200));
            scan(expect(a.send("PUT", dm + "/read", Map.of("lastReadSeq", 0), null), 200));
            String path = conversations + "/"
                    + scan(expect(
                                    a.send(
                                            "POST",
                                            conversations + "/groups",
                                            Map.of("name", "Team", "memberIds", List.of(b.user.value())),
                                            UUID.randomUUID()),
                                    201))
                            .get("id")
                            .asString();
            for (var client : List.of(x, y)) {
                scan(client.next("conversation.created"));
                scan(client.next("message.created"));
            }
            scan(expect(
                    a.send("POST", path + "/members", Map.of("userIds", List.of(c.user.value())), UUID.randomUUID()),
                    200));
            for (var client : List.of(x, y)) {
                scan(client.next("message.created"));
                scan(client.next("conversation.updated"));
            }
            scan(expect(a.get(path + "/members"), 200));
            scan(expect(a.patch(path, Map.of("name", "Renamed")), 200));
            for (var client : List.of(x, y)) {
                scan(client.next("message.created"));
                scan(client.next("conversation.updated"));
            }
            scan(expect(a.get(path + "/messages"), 200));
            scan(expect(a.get("/v1/orgs/" + org.value() + "/audit-log"), 200));
        }
    }
}
