package com.lalo.chat.internal.web;

import static com.lalo.identity.spi.MembershipStatus.*;
import static org.assertj.core.api.Assertions.*;

import java.util.*;
import org.junit.jupiter.api.*;

class ConversationResponseSchemaTests {
    @Test
    @DisplayName("CHT-11: only caller read state")
    void schema() throws Exception {
        var schema = new tools.jackson.databind.json.JsonMapper().readTree(new java.io.File("api/openapi.json"));
        assertThat(schema.at("/components/schemas/ConversationResponse/properties")
                        .propertyNames())
                .containsExactlyInAnyOrder(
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
