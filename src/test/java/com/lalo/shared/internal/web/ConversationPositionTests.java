package com.lalo.shared.internal.web;

import static com.lalo.identity.spi.MembershipStatus.*;
import static org.assertj.core.api.Assertions.*;

import com.lalo.chat.internal.conversation.ConversationPosition;
import java.time.Instant;
import java.util.*;
import org.junit.jupiter.api.*;

class ConversationPositionTests {
    @Test
    void strict() {
        var codec = new JsonCursorCodec();
        var id = UUID.randomUUID();
        var valid = new ConversationPosition(1, "lastMessageAtDesc", id, "ALL", false, Instant.EPOCH, id);
        assertThat(codec.decode(codec.encode(valid), ConversationPosition.class))
                .isEqualTo(valid);
        var json = new tools.jackson.databind.json.JsonMapper().writeValueAsString(valid);
        for (var bad : List.of(
                json.replace("ALL", "OTHER"),
                json.replace("lastMessageAtDesc", "bad"),
                json.replace("1970", "1971"),
                json.replace("1,", "2,"),
                json.replace("{", "{\"extra\":true,"),
                json.replace("\"ALL\"", "null"))) {
            assertThatThrownBy(() -> codec.decode(
                            Base64.getUrlEncoder().withoutPadding().encodeToString(bad.getBytes()),
                            ConversationPosition.class))
                    .isInstanceOf(com.lalo.shared.ApiException.class);
        }
    }
}
