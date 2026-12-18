package com.lalo.chat.internal.conversation;

import com.lalo.chat.internal.message.MessageView.MessageKind;
import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

public record LastMessage(
        UUID lastId,
        long lastMessageSeq,
        MessageKind lastKind,
        @Nullable UUID lastSenderId,
        int lastVersion,
        @Nullable String lastText,
        Instant lastCreatedAt,
        @Nullable Instant lastEditedAt,
        @Nullable Instant lastDeletedAt,
        @Nullable String lastSystemEvent) {
    @Override
    public String toString() {
        return "LastMessage[id=" + lastId + "]";
    }
}
