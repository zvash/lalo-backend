package fixture.isolation;

import static fixture.isolation.Actor.*;
import static org.awaitility.Awaitility.await;

import fixture.mail.Mailbox;
import java.time.Duration;
import java.util.*;
import tools.jackson.databind.JsonNode;

public final class TenantWorld {
    public final IsolationClient http;
    public final StateDigest state;
    final String run = UUID.randomUUID().toString().substring(0, 12);
    public final String orgA, orgB;
    private final Map<String, String> parents = new HashMap<>();

    public String firstWorkspace(Actor owner, String organization) {
        String ws = http.get(owner, "/v1/me/workspaces")
                .valueStream()
                .filter(w -> w.path("orgId").asString("").equals(organization))
                .findFirst()
                .orElseThrow()
                .get("workspaceId")
                .asString();
        if (ws.equals(organization)) throw new AssertionError("Expected distinct IDs");
        parents.put(ws, organization);
        return ws;
    }

    public final String a, b, groupB, ahmedGroup;
    final Map<Actor, JsonNode> profiles = new EnumMap<>(Actor.class);
    public final Map<String, String> markers = new HashMap<>();
    final Map<Resource, String> resourcesA = new EnumMap<>(Resource.class), resourcesB = new EnumMap<>(Resource.class);
    final String pending, revoked, expires;

    public String id(Actor actor) {
        return profiles.get(actor).get("userId").asString();
    }

    String name(Actor actor) {
        return profiles.get(actor).get("displayName").asString();
    }

    public TenantWorld(IsolationClient http, StateDigest state) {
        this.http = http;
        this.state = state;
        for (var actor : Actor.values()) profiles.put(actor, http.get(actor, "/v1/me"));
        for (var actor : List.of(OLIVIA, INES))
            for (var field : List.of("userId", "displayName", "email"))
                markers.put(profiles.get(actor).get(field).asString(), "member " + field);
        var org = http.send(
                        OLIVIA,
                        "POST",
                        "/v1/orgs",
                        Map.of(
                                "name",
                                "Acme Design " + run,
                                "slug",
                                "acme-" + run,
                                "username",
                                "o-" + run,
                                "description",
                                "isolation-canary-" + UUID.randomUUID()))
                .expect(201);
        for (String key : List.of("id", "name", "slug", "description"))
            markers.put(org.get(key).asString(), "organization " + key);
        orgA = org.get("id").asString();
        a = firstWorkspace(OLIVIA, orgA);
        markers.put(a, "workspace ID");
        orgB = http.send(GUS, "POST", "/v1/orgs", Map.of("name", "Globex " + run, "slug", "globex-" + run))
                .expect(201)
                .get("id")
                .asString();
        b = firstWorkspace(GUS, orgB);
        join(OLIVIA, a, INES, "MEMBER");
        for (var actor : List.of(OLIVIA, INES)) {
            var names = http.send(
                            actor,
                            "PATCH",
                            "/v1/workspaces/" + a + "/members/me",
                            Map.of("nickname", "Nick" + actor.name() + run))
                    .expect(200);
            for (String key : List.of("username", "nickname"))
                markers.put(names.get(key).asString(), "member " + key);
        }
        join(OLIVIA, a, MEHMET, "MEMBER");
        join(OLIVIA, a, SARA, "ADMIN");
        join(OLIVIA, a, AHMED, "ADMIN");
        join(GUS, b, AHMED, "ADMIN");
        join(GUS, b, MEHMET, "MEMBER");
        join(GUS, b, SARA, "MEMBER");
        http.send(MEHMET, "POST", "/v1/workspaces/" + a + "/leave", null).expect(204);
        http.send(OLIVIA, "DELETE", "/v1/workspaces/" + a + "/members/" + id(SARA), null)
                .expect(204);
        var live = invite(OLIVIA, a, "pending-" + run + "@isolation.test", "MEMBER");
        pending = live.token;
        expires = live.expires;
        resourcesA.put(Resource.A_USER, id(INES));
        resourcesB.put(Resource.A_USER, id(SARA));
        direct(AHMED, a, OLIVIA);
        resourcesA.put(Resource.A_CONVERSATION, direct(AHMED, a, INES));
        resourcesA.put(Resource.A_GROUP_MEMBER, id(INES));
        resourcesB.put(Resource.A_GROUP_MEMBER, id(SARA));
        ahmedGroup = http.send(
                        AHMED,
                        "POST",
                        "/v1/workspaces/" + b + "/conversations/groups",
                        Map.of("name", "Test", "memberIds", List.of(id(GUS))))
                .expect(201)
                .get("id")
                .asString();
        groupB = http.send(
                        GUS,
                        "POST",
                        "/v1/workspaces/" + b + "/conversations/groups",
                        Map.of("name", "Test", "memberIds", List.of(id(AHMED))))
                .expect(201)
                .get("id")
                .asString();
        resourcesB.put(Resource.A_CONVERSATION, direct(GUS, b, AHMED));
        var text = "Private-" + UUID.randomUUID();
        var posted = http.send(
                        AHMED,
                        "POST",
                        "/v1/workspaces/" + a + "/conversations/" + resourcesA.get(Resource.A_CONVERSATION)
                                + "/messages",
                        Map.of("clientMessageId", UUID.randomUUID(), "text", text),
                        null)
                .expect(201);
        resourcesA.put(Resource.A_MESSAGE, posted.get("id").asString());
        markers.put(resourcesA.get(Resource.A_MESSAGE), "message ID");
        var other = http.send(
                        GUS,
                        "POST",
                        "/v1/workspaces/" + b + "/conversations/" + resourcesB.get(Resource.A_CONVERSATION)
                                + "/messages",
                        Map.of("clientMessageId", UUID.randomUUID(), "text", "Test"),
                        null)
                .expect(201);
        resourcesB.put(Resource.A_MESSAGE, other.get("id").asString());
        markers.put(text, "message text");
        markers.put(resourcesA.get(Resource.A_CONVERSATION), "conversation ID");
        resourcesA.put(Resource.A_MEMBER, id(INES));
        resourcesA.put(Resource.A_INVITATION, live.id);
        resourcesB.put(Resource.A_MEMBER, id(SARA));
        var old = invite(OLIVIA, a, "revoked-" + run + "@isolation.test", "MEMBER");
        revoked = old.token;
        http.send(OLIVIA, "DELETE", "/v1/orgs/" + orgA + "/invitations/" + old.id, null)
                .expect(204);
        state.drain();
        for (var row : http.pages(OLIVIA, "/v1/orgs/" + orgA + "/audit-log"))
            markers.put(row.get("id").asString(), "audit ID");
    }

    String bPrefix;

    public void awaitSearch() {
        resourcesA.put(Resource.A_USER_FILTER, id(INES));
        resourcesB.put(Resource.A_USER_FILTER, id(GUS));
        resourcesA.put(Resource.A_CONVERSATION_FILTER, resourcesA.get(Resource.A_CONVERSATION));
        resourcesB.put(Resource.A_CONVERSATION_FILTER, resourcesB.get(Resource.A_CONVERSATION));
        for (int i = 0; i < 2; i++)
            http.send(
                            AHMED,
                            "POST",
                            "/v1/workspaces/" + a + "/conversations/" + resourcesA.get(Resource.A_CONVERSATION)
                                    + "/messages",
                            Map.of("clientMessageId", UUID.randomUUID(), "text", "Test"))
                    .expect(201);
        state.drain();
        await().atMost(Duration.ofSeconds(5))
                .pollInterval(Duration.ofMillis(500))
                .until(() -> http.get(AHMED, "/v1/workspaces/" + a + "/search/messages?q=Test")
                                        .path("items")
                                        .size()
                                >= 2
                        && http.get(GUS, "/v1/workspaces/" + b + "/search/messages?q=Test")
                                        .path("items")
                                        .size()
                                > 0);
        bPrefix = http.pages(GUS, "/v1/workspaces/" + b + "/members").stream()
                .filter(m -> id(GUS).equals(m.path("userId").asString("")))
                .findFirst()
                .orElseThrow()
                .path("username")
                .asString()
                .substring(0, 3);
        await().atMost(Duration.ofSeconds(5))
                .pollInterval(Duration.ofMillis(500))
                .until(() -> http.get(OLIVIA, "/v1/workspaces/" + a + "/search/members?q=Nick")
                                        .path("items")
                                        .size()
                                >= 2
                        && http.get(GUS, "/v1/workspaces/" + b + "/search/members?q=" + bPrefix)
                                        .path("items")
                                        .size()
                                > 0);
    }

    private record Invitation(String id, String token, String expires) {}

    private Invitation invite(Actor owner, String org, String address, String role) {
        var count = state.mail.sends();
        String previous = state.mail.text(address);
        var item = http.send(
                        owner,
                        "POST",
                        "/v1/orgs/" + parents.get(org) + "/invitations",
                        Map.of("emails", List.of(address), "role", role))
                .expect(200)
                .at("/items/0");
        await().atMost(Duration.ofSeconds(15))
                .until(() -> state.mail.sends() > count && !Objects.equals(previous, state.mail.text(address)));
        state.drain();
        var invitation = new Invitation(
                item.get("invitationId").asString(),
                Mailbox.tokenIn(state.mail.text(address)),
                item.get("expiresAt").asString());
        if (org.equals(a)) {
            markers.put(invitation.id, "invitation ID");
            markers.put(invitation.token, "invitation token");
            if (address.endsWith("@isolation.test")) markers.put(address, "recipient");
        } else if (org.equals(b)) resourcesB.put(Resource.A_INVITATION, invitation.id);
        return invitation;
    }

    public String direct(Actor actor, String org, Actor peer) {
        return http.send(
                        actor,
                        "POST",
                        "/v1/workspaces/" + org + "/conversations/direct",
                        Map.of("userId", id(peer)),
                        null)
                .expect(201)
                .get("id")
                .asString();
    }

    public void join(Actor owner, String org, Actor actor, String role) {
        var invite = invite(owner, org, profiles.get(actor).get("email").asString(), role);
        http.send(
                        actor,
                        "POST",
                        "/v1/invitations/" + invite.token + "/accept",
                        actor == INES && org.equals(a) ? Map.of("username", "i-" + run) : null)
                .expect(200);
        if (actor == AHMED)
            http.send(owner, "PATCH", "/v1/workspaces/" + org + "/members/" + id(actor), Map.of("role", "OWNER"))
                    .expect(200);
    }
}
