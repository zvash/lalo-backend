package fixture.isolation.conversation;

import static fixture.isolation.Actor.*;

import fixture.isolation.*;
import fixture.isolation.conversation.ConversationCase.*;
import java.util.*;

public final class ChatConversationWorld implements ConversationWorld {
    private final TenantWorld world;
    private final UUID org, direct, messageId;
    private final String text = "Private-" + UUID.randomUUID();
    private final String replayText = "Replay-" + UUID.randomUUID();

    public ChatConversationWorld(TenantWorld world) {
        this.world = world;
        var run = UUID.randomUUID().toString().substring(0, 12);
        var id = http().send(OLIVIA, "POST", "/v1/orgs", Map.of("name", "Initech Lab " + run, "slug", "initech-" + run))
                .expect(201)
                .get("id")
                .asString();
        org = UUID.fromString(id);
        world.join(OLIVIA, id, INES, "MEMBER");
        world.join(OLIVIA, id, AHMED, "ADMIN");
        direct = UUID.fromString(world.direct(OLIVIA, id, INES));
        var posted = http().send(
                        OLIVIA,
                        "POST",
                        "/v1/orgs/" + id + "/conversations/" + direct + "/messages",
                        Map.of("clientMessageId", UUID.randomUUID(), "text", text),
                        null)
                .expect(201);
        messageId = UUID.fromString(posted.get("id").asString());
        world.state.drain();
    }

    public IsolationClient http() {
        return world.http;
    }

    public UUID org() {
        return org;
    }

    public UUID conversation(Kind kind) {
        if (kind != Kind.DIRECT) throw new IllegalArgumentException();
        return direct;
    }

    public Actor participant(Kind kind) {
        return INES;
    }

    public Map<Outsider, Actor> outsiders(Kind kind) {
        return Map.of(Outsider.NEVER_JOINED, AHMED);
    }

    public Map<String, String> hiddenValues(Kind kind) {
        return Map.of(
                messageId.toString(),
                "message ID",
                text,
                "message",
                replayText,
                "stored message",
                direct.toString(),
                "conversation ID",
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
        world.join(OLIVIA, id, MEHMET, "MEMBER");
        var dm = world.direct(MEHMET, id, OLIVIA);
        var body = Map.of("clientMessageId", UUID.randomUUID(), "text", replayText);
        return List.of(new ReplayScenario(
                "Send retry after organization removal",
                () -> http().send(MEHMET, "POST", "/v1/orgs/" + id + "/conversations/" + dm + "/messages", body, null),
                () -> {
                    http().send(OLIVIA, "DELETE", "/v1/orgs/" + id + "/members/" + world.id(MEHMET), null)
                            .expect(204);
                    world.state.drain();
                },
                "NOT_A_MEMBER"));
    }

    public Set<Kind> kinds() {
        return Set.of(Kind.DIRECT);
    }

    public UUID message(Kind kind) {
        return messageId;
    }
}
