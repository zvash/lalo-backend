package com.lalo.chat.internal.message;

import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

public record MessageView(
        UUID id,
        long seq,
        MessageKind kind,
        @Nullable UUID senderId,
        @Nullable UUID clientMessageId,
        @Nullable String body,
        int version,
        Instant createdAt,
        @Nullable Instant editedAt,
        @Nullable Instant deletedAt,
        @Nullable String systemEvent) {
    public enum MessageKind {
        USER,
        SYSTEM
    }

    @Override
    public String toString() {
        return "MessageView[id=" + id + ", seq=" + seq + "]";
    }
}
