package comms.search;

import static comms.identity.spi.MembershipStatus.*;
import static comms.identity.spi.OrganizationRole.*;
import static org.assertj.core.api.Assertions.*;

import comms.organizations.events.MemberRole;
import comms.shared.WorkspaceId;
import fixture.chat.ChatRequests;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import tools.jackson.databind.JsonNode;

class MessageSearchAccessIT extends SearchFixture {
    final String marker = "probe" + UUID.randomUUID().toString().replace("-", "");

    @Autowired
    comms.organizations.internal.membership.MembershipService memberships;

    @Autowired
    org.springframework.transaction.support.TransactionTemplate tx;

    @Autowired
    comms.chat.ExitCleanupHold hold;

    ChatRequests c;

    String path() {
        return "/v1/workspaces/" + org.value() + "/search/messages?q=" + marker;
    }

    JsonNode find(ChatRequests caller, String suffix) {
        var result = caller.get(path() + suffix);
        assertThat(result.getStatusCode().value()).isEqualTo(200);
        return JSON.readTree(result.getBody());
    }

    void hits(ChatRequests caller, int count) {
        var result = find(caller, "");
        assertThat(result.path("items").size()).isEqualTo(count);
        if (count == 0) assertThat(result.toString().contains(marker)).isFalse();
    }

    JsonNode post(String route, Object data, int expected) {
        var reply = a.client
                .post()
                .uri(ChatRequests.path(org) + route)
                .headers(h -> h.setBearerAuth(a.token))
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .contentType(MediaType.APPLICATION_JSON)
                .body(data)
                .retrieve()
                .toEntity(String.class);
        assertThat(reply.getStatusCode().value()).isEqualTo(expected);
        return JSON.readTree(reply.getBody());
    }

    UUID group(boolean include) {
        c = new ChatRequests(port);
        rows.put(org, c.user, MEMBER, ACTIVE);
        return UUID.fromString(post(
                        "groups",
                        Map.of(
                                "name",
                                marker,
                                "memberIds",
                                include ? List.of(c.user.value(), b.user.value()) : List.of(c.user.value())),
                        201)
                .path("id")
                .asString());
    }

    void postMarker(ChatRequests caller, WorkspaceId tenant, UUID id) {
        var reply = caller.send(tenant, id, Map.of("text", marker, "clientMessageId", UUID.randomUUID()));
        assertThat(reply.getStatusCode().value()).isEqualTo(201);
    }

    void refresh() {
        awaitIndexed();
        engine.refresh(MESSAGES);
    }

    void remove(UUID group) {
        var reply = a.client
                .delete()
                .uri(ChatRequests.path(org) + group + "/members/" + b.user.value())
                .headers(h -> h.setBearerAuth(a.token))
                .retrieve()
                .toBodilessEntity();
        assertThat(reply.getStatusCode().value()).isEqualTo(204);
    }

    void add(UUID group) {
        post(group + "/members", Map.of("userIds", List.of(b.user.value())), 200);
    }

    @Test
    @DisplayName("SRC-07 GRP-09 Immediate loss after leaving")
    void leave() {
        var group = group(true);
        postMarker(c, org, group);
        refresh();
        hits(b, 1);
        var result = b.client
                .post()
                .uri(ChatRequests.path(org) + group + "/leave")
                .headers(h -> h.setBearerAuth(b.token))
                .retrieve()
                .toBodilessEntity();
        assertThat(result.getStatusCode().value()).isEqualTo(204);
        hits(b, 0);
        hits(a, 1);
    }

    @Test
    @DisplayName("SRC-07 GRP-08 Immediate loss after removal")
    void removal() {
        var group = group(true);
        postMarker(c, org, group);
        refresh();
        hits(b, 1);
        remove(group);
        hits(b, 0);
        hits(a, 1);
    }

    @Test
    @DisplayName("SRC-07 GRP-06 Immediate access to history")
    void join() {
        var group = group(false);
        for (int i = 0; i < 3; i++) postMarker(c, org, group);
        refresh();
        hits(a, 3);
        hits(b, 0);
        add(group);
        hits(b, 3);
    }

    @Test
    @DisplayName("SRC-07 No system messages")
    void systemMessages() {
        var group = group(false);
        add(group);
        remove(group);
        var response = a.client
                .patch()
                .uri(ChatRequests.path(org) + group)
                .headers(h -> h.setBearerAuth(a.token))
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("name", marker + "new"))
                .retrieve()
                .toBodilessEntity();
        assertThat(response.getStatusCode().value()).isEqualTo(200);
        refresh();
        hits(a, 0);
        assertThat(engine.all(MESSAGES, org)).isEmpty();
    }

    @Test
    @DisplayName("SRC-07 Other organizations")
    void otherOrganizations() {
        var peer = new ChatRequests(port);
        var tenant = peer.workspace;
        rows.put(tenant, peer.user, OWNER, ACTIVE);
        rows.put(tenant, a.user, MEMBER, ACTIVE);
        var id =
                UUID.fromString(body(a.direct(tenant, peer.user), 201).get("id").asString());
        postMarker(peer, tenant, id);
        refresh();
        hits(a, 0);
        assertThat(find(a, "&conversationId=" + id).equals(find(a, "&conversationId=" + UUID.randomUUID())))
                .isTrue();
        assertThat(find(a, "&with=" + peer.user.value()).equals(find(a, "&with=" + UUID.randomUUID())))
                .isTrue();
    }

    @Test
    @DisplayName("SRC-07 GRP-14 Rejoin before cleanup")
    void organizationExit() {
        var group = group(true);
        postMarker(c, org, group);
        postMarker(a, org, dm);
        refresh();
        hits(b, 2);
        hold.fail();
        try {
            memberships.leave(b.user, new comms.shared.OrgId(org.value()));
            assertThat(b.get(path()).getStatusCode().value()).isEqualTo(403);
            tx.executeWithoutResult(
                    s -> memberships.join(new comms.shared.OrgId(org.value()), b.user, MemberRole.MEMBER));
            hits(b, 1);
            assertThat(find(b, "").at("/items/0/conversationId").asString()).isEqualTo(dm.toString());
        } finally {
            hold.resume();
        }
    }

    @Test
    @DisplayName("SRC-07 CHT-12 ORG-19 DM survives peer exit without names")
    void directAfterPeerExit() {
        postMarker(b, org, dm);
        refresh();
        hits(a, 1);
        memberships.leave(b.user, new comms.shared.OrgId(org.value()));
        var page = find(a, "&with=" + b.user.value());
        assertThat(page.path("items").size()).isOne();
        assertThat(page.at("/people/0/status").asString()).isEqualTo("REMOVED");
        for (String field : List.of("username", "nickname"))
            assertThat(page.at("/people/0/" + field).isNull()).isTrue();
        assertThat(b.get(path()).getStatusCode().value()).isEqualTo(403);
    }
}
