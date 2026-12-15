package com.lalo.chat.internal.web;

import com.lalo.shared.*;
import java.util.List;
import java.util.UUID;

final class ConversationIds {
    private ConversationIds() {}

    static ConversationId parse(String value) {
        try {
            var id = UUID.fromString(value);
            if (id.toString().equalsIgnoreCase(value)) return new ConversationId(id);
        } catch (IllegalArgumentException ignored) {
        }
        throw ApiException.validation(List.of(new FieldViolation("id", "INVALID_FORMAT", "Use the correct format.")));
    }
}
