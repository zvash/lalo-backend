package fixture.isolation.conversation;

import static fixture.isolation.conversation.ConversationCase.*;

import fixture.isolation.*;
import java.util.*;

public interface ConversationWorld {
    IsolationClient http();

    UUID org();

    default String memberId() {
        throw new UnsupportedOperationException();
    }

    UUID conversation(Kind kind);

    Actor participant(Kind kind);

    Map<Outsider, Actor> outsiders(Kind kind);

    Map<String, String> hiddenValues(Kind kind);

    Map<String, String> digest();

    List<ReplayScenario> replayScenarios();

    Set<Kind> kinds();

    UUID message(Kind kind);
}
