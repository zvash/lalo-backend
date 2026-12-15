package com.lalo.chat.internal.conversation;

import com.lalo.chat.events.ConversationKind;
import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

public record ConversationView(
        UUID id,
        ConversationKind kind,
        Instant createdAt,
        long lastSeq,
        @Nullable Instant lastMessageAt,
        long lastReadSeq,
        @Nullable UUID otherUserId) {}
