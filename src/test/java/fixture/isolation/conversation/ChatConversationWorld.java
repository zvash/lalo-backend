package fixture.isolation.conversation;

import static fixture.isolation.Actor.*;

import fixture.isolation.*;
import fixture.isolation.conversation.ConversationCase.*;
import java.util.*;

public final class ChatConversationWorld implements ConversationWorld {
    private final TenantWorld world;
    private final UUID org, direct;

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
        return Map.of(direct.toString(), "conversation ID", world.id(OLIVIA), "creator", world.id(INES), "peer");
    }

    public Map<String, String> digest() {
        return world.state.chat(org);
    }

    public List<ReplayScenario> replayScenarios() {
        return List.of();
    }
}
