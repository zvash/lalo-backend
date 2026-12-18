package com.lalo.chat.internal.web;

import static org.assertj.core.api.Assertions.*;

import java.util.*;
import org.junit.jupiter.api.*;

class ConversationResponseSchemaTests {
    @Test
    @DisplayName("CHT-11: only caller read state")
    void schema() throws Exception {
        var schema = new tools.jackson.databind.json.JsonMapper().readTree(new java.io.File("api/openapi.json"));
        for (var name : List.of("otherUser", "lastMessage")) {
            var choices = schema.at("/components/schemas/ConversationResponse/properties/" + name + "/oneOf");
            assertThat(choices.at("/0/$ref").asString()).startsWith("#/components/schemas/");
            assertThat(choices.at("/1/type").asString()).isEqualTo("null");
        }
        assertThat(schema.at("/components/schemas/ConversationResponse/properties")
                        .propertyNames())
                .containsExactlyInAnyOrder(
                        "name",
                        "creatorId",
                        "memberCount",
                        "id",
                        "kind",
                        "createdAt",
                        "lastSeq",
                        "lastReadSeq",
                        "lastMessageAt",
                        "otherUserId",
                        "otherUser",
                        "unreadCount",
                        "lastMessage");
    }
}
