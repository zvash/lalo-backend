package com.lalo.chat;

import com.lalo.shared.ConversationId;
import com.lalo.shared.UserId;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** The stored state of one USER message for the search index. A deleted message has no body. Never log the body. */
public record ExportedMessage(
        UUID id,
        ConversationId conversationId,
        UserId senderId,
        long seq,
        int version,
        @Nullable String body,
        Instant createdAt,
        @Nullable Instant editedAt) {
    public ExportedMessage {
        Objects.requireNonNull(id);
        Objects.requireNonNull(conversationId);
        Objects.requireNonNull(senderId);
        Objects.requireNonNull(createdAt);
    }

    public boolean deleted() {
        return body == null;
    }

    @Override
    public String toString() {
        return "ExportedMessage[id=" + id + ", conversationId=" + conversationId.value() + ", seq=" + seq + ", version="
                + version + ", body=<redacted>]";
    }
}
