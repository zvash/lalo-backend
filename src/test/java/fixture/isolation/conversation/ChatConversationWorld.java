package fixture.isolation.conversation;

import static fixture.isolation.Actor.*;

import fixture.isolation.*;
import fixture.isolation.conversation.ConversationCase.*;
import java.util.*;

public final class ChatConversationWorld implements ConversationWorld {
    private final TenantWorld world;
    private final UUID org, direct, messageId, group, closed, groupMessage;
    private final String text = "Private-" + UUID.randomUUID();
    private final String replayText = "Replay-" + UUID.randomUUID();

    public ChatConversationWorld(TenantWorld world) {
        this.world = world;
        var run = UUID.randomUUID().toString().substring(0, 12);
        var parent = http().send(
                        OLIVIA, "POST", "/v1/orgs", Map.of("name", "Initech Lab " + run, "slug", "initech-" + run))
                .expect(201)
                .get("id")
                .asString();
        var id = world.firstWorkspace(OLIVIA, parent);
        org = UUID.fromString(id);
        world.join(OLIVIA, id, INES, "MEMBER");
        world.join(OLIVIA, id, AHMED, "ADMIN");
        world.join(OLIVIA, id, MEHMET, "MEMBER");
        direct = UUID.fromString(world.direct(OLIVIA, id, INES));
        var posted = http().send(
                        OLIVIA,
                        "POST",
                        "/v1/workspaces/" + id + "/conversations/" + direct + "/messages",
                        Map.of("clientMessageId", UUID.randomUUID(), "text", text),
                        null)
                .expect(201);
        messageId = UUID.fromString(posted.get("id").asString());
        for (var user : List.of(SARA, GUS)) world.join(OLIVIA, id, user, "MEMBER");
        var base = "/v1/workspaces/" + id + "/conversations/";
        group = UUID.fromString(http().send(
                        OLIVIA,
                        "POST",
                        base + "groups",
                        Map.of(
                                "name",
                                "Private group",
                                "memberIds",
                                List.of(world.id(INES), world.id(GUS), world.id(SARA))))
                .expect(201)
                .get("id")
                .asString());
        groupMessage = UUID.fromString(http().send(
                        OLIVIA,
                        "POST",
                        base + group + "/messages",
                        Map.of("clientMessageId", UUID.randomUUID(), "text", text),
                        null)
                .expect(201)
                .get("id")
                .asString());
        closed = UUID.fromString(http().send(
                        OLIVIA,
                        "POST",
                        base + "groups",
                        Map.of("name", "Closed group", "memberIds", List.of(world.id(INES))))
                .expect(201)
                .get("id")
                .asString());
        leave(group, SARA);
        remove(group, GUS);
        leave(closed, INES);
        leave(closed, OLIVIA);
        world.state.drain();
    }

    public IsolationClient http() {
        return world.http;
    }

    String phrase() {
        return text;
    }

    String peer() {
        return world.id(INES);
    }

    public UUID org() {
        return org;
    }

    public UUID conversation(Kind kind) {
        if (kind != Kind.DIRECT) return kind == Kind.GROUP ? group : closed;
        return direct;
    }

    public Actor participant(Kind kind) {
        return INES;
    }

    private Outsider rejoined;

    public ReplayScenario rejoin(Outsider role) {
        var base = "/v1/workspaces/" + org;
        var path = base + "/conversations/" + group + "/members";
        http().send(OLIVIA, "POST", path, Map.of("userIds", List.of(world.id(MEHMET))))
                .expect(200);
        var key = UUID.randomUUID().toString();
        return new ReplayScenario(
                role.name(),
                () -> http().send(MEHMET, "POST", path, Map.of("userIds", List.of(world.id(INES))), key),
                () -> {
                    http().send(OLIVIA, "DELETE", base + "/members/" + world.id(MEHMET), null)
                            .expect(204);
                    world.state.holdExit(role == Outsider.REJOINED_BEFORE_CLEANUP);
                    passedExit(http().send(MEHMET, "GET", base + "/search/messages?q=Test", null));
                    world.state.drain();
                    world.join(OLIVIA, org.toString(), MEHMET, "MEMBER");
                    world.state.drain();
                    rejoined = role;
                },
                "CONVERSATION_NOT_FOUND");
    }

    private void passedExit(IsolationClient.Reply reply) {
        NoData.passed(new NoData(hiddenValues(Kind.GROUP)).denied(reply, 403, "NOT_A_MEMBER"));
    }

    public void finishRejoin() {
        rejoined = null;
        world.state.holdExit(false);
    }

    public Map<Outsider, Actor> outsiders(Kind kind) {
        if (kind == Kind.GROUP && rejoined != null)
            return Map.of(
                    Outsider.NEVER_JOINED,
                    AHMED,
                    Outsider.LEFT_GROUP,
                    SARA,
                    Outsider.REMOVED_FROM_GROUP,
                    GUS,
                    rejoined,
                    MEHMET);
        if (kind == Kind.GROUP)
            return Map.of(Outsider.NEVER_JOINED, AHMED, Outsider.LEFT_GROUP, SARA, Outsider.REMOVED_FROM_GROUP, GUS);
        return Map.of(Outsider.NEVER_JOINED, AHMED);
    }

    public Map<String, String> hiddenValues(Kind kind) {
        return Map.of(
                message(kind).toString(),
                "message",
                "Private group",
                "name",
                "Closed group",
                "name",
                conversation(kind).toString(),
                "message ID",
                text,
                "message",
                replayText,
                "stored message",
                world.id(OLIVIA),
                "creator",
                world.id(INES),
                "peer");
    }

    public Map<String, String> digest() {
        return world.state.chat(org);
    }

    public List<ReplayScenario> replayScenarios() {
        var id = org.toString();

        var dm = world.direct(MEHMET, id, OLIVIA);
        var body = Map.of("clientMessageId", UUID.randomUUID(), "text", replayText);
        var key = UUID.randomUUID().toString();
        var url = "/v1/workspaces/" + id + "/conversations/groups";
        var payload = Map.of("name", "Replay group", "memberIds", List.of(world.id(INES)));
        var created = new UUID[1];
        var addKey = UUID.randomUUID().toString();
        var addGroup = UUID.fromString(
                http().send(OLIVIA, "POST", url, payload).expect(201).get("id").asString());
        return List.of(
                new ReplayScenario(
                        "Add after group removal",
                        () -> http().send(
                                        INES,
                                        "POST",
                                        "/v1/workspaces/" + id + "/conversations/" + addGroup + "/members",
                                        Map.of("userIds", List.of(world.id(MEHMET))),
                                        addKey),
                        () -> {
                            remove(addGroup, INES);
                            world.state.drain();
                        },
                        "CONVERSATION_NOT_FOUND"),
                new ReplayScenario(
                        "Group create after leaving",
                        () -> {
                            var reply = http().send(OLIVIA, "POST", url, payload, key);
                            if (reply.status() == 201)
                                created[0] =
                                        UUID.fromString(reply.body().get("id").asString());
                            return reply;
                        },
                        () -> {
                            leave(created[0], OLIVIA);
                            world.state.drain();
                        },
                        "CONVERSATION_NOT_FOUND"),
                new ReplayScenario(
                        "Send retry after organization removal",
                        () -> http().send(
                                        MEHMET,
                                        "POST",
                                        "/v1/workspaces/" + id + "/conversations/" + dm + "/messages",
                                        body,
                                        null),
                        () -> {
                            http().send(OLIVIA, "DELETE", "/v1/workspaces/" + id + "/members/" + world.id(MEHMET), null)
                                    .expect(204);
                            world.state.drain();
                        },
                        "NOT_A_MEMBER"));
    }

    public Set<Kind> kinds() {
        return EnumSet.allOf(Kind.class);
    }

    public UUID message(Kind kind) {
        return kind == Kind.DIRECT ? messageId : groupMessage;
    }

    public String memberId() {
        return world.id(INES);
    }

    private void leave(UUID id, Actor actor) {
        http().send(actor, "POST", "/v1/workspaces/" + org + "/conversations/" + id + "/leave", null, null)
                .expect(204);
    }

    private void remove(UUID id, Actor target) {
        http().send(
                        OLIVIA,
                        "DELETE",
                        "/v1/workspaces/" + org + "/conversations/" + id + "/members/" + world.id(target),
                        null)
                .expect(204);
    }
}
