package fixture.isolation.conversation;

import static fixture.isolation.Actor.*;
import static fixture.isolation.conversation.ConversationCase.*;
import static fixture.web.ProbeConversations.*;

import fixture.isolation.*;
import fixture.web.*;
import java.util.*;

public record ProbeConversationWorld(IsolationClient http, ProbeGroups groups) implements ConversationWorld {
    public UUID org() {
        return ORG;
    }

    public UUID conversation(Kind kind) {
        return switch (kind) {
            case DIRECT -> X_CONVERSATION;
            case GROUP -> Y_CONVERSATION;
            case CLOSED_GROUP -> CLOSED_CONVERSATION;
        };
    }

    public Actor participant(Kind kind) {
        return kind == Kind.GROUP ? INES : OLIVIA;
    }

    public Map<Outsider, Actor> outsiders(Kind kind) {
        return kind == Kind.GROUP
                ? Map.of(Outsider.NEVER_JOINED, OLIVIA, Outsider.LEFT_GROUP, MEHMET, Outsider.REMOVED_FROM_GROUP, SARA)
                : Map.of(Outsider.NEVER_JOINED, INES);
    }

    public Map<String, String> hiddenValues(Kind kind) {
        return Map.of("hidden-message-" + kind, "message", "hidden-name-" + kind, "name");
    }

    public Map<String, String> digest() {
        return Map.of("calls", Integer.toString(groups.calls()));
    }

    public List<ReplayScenario> replayScenarios() {
        return List.of(scenario(true));
    }

    public ReplayScenario scenario(boolean revoke) {
        var id = UUID.fromString(http.send(
                        OLIVIA,
                        "POST",
                        "/v1/probe/groups",
                        Map.of("name", "Probe", "memberIds", List.of(UUID.randomUUID())))
                .expect(201)
                .get("id")
                .asString());
        String key = UUID.randomUUID().toString();
        var members = List.of(UUID.randomUUID());
        return new ReplayScenario(
                "add members",
                () -> http.send(OLIVIA, "POST", "/v1/probe/groups/" + id + "/members", members, key),
                () -> {
                    if (revoke) groups.removeCreator(id);
                },
                "CONVERSATION_NOT_FOUND");
    }

    public Set<Kind> kinds() {
        return EnumSet.allOf(Kind.class);
    }

    public UUID message(Kind kind) {
        throw new UnsupportedOperationException();
    }
}
