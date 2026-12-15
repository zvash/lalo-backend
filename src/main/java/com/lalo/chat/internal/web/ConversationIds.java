package com.lalo.chat.internal.web;

import com.lalo.shared.*;
import java.util.List;
import java.util.UUID;

final class ConversationIds {
    private ConversationIds() {}

    static ConversationId parse(String value) {
        return new ConversationId(parse(value, "id"));
    }

    static UUID parse(String value, String field) {
        try {
            var id = UUID.fromString(value);
            if (id.toString().equalsIgnoreCase(value)) return id;
        } catch (IllegalArgumentException ignored) {
        }
        throw ApiException.validation(List.of(new FieldViolation(field, "INVALID_FORMAT", "Use the correct format.")));
    }
}
