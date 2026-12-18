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
        @Nullable UUID otherUserId,
        @Nullable LastMessage lastMessage,
        @Nullable String name,
        @Nullable UUID creatorId,
        int memberCount,
        @Nullable Person otherUser) {
    @Override
    public String toString() {
        return "ConversationView[id=" + id + "]";
    }

    public long unreadCount() {
        return lastSeq - lastReadSeq;
    }

    ConversationView withOtherUser(Person person) {
        return new ConversationView(
                id,
                kind,
                createdAt,
                lastSeq,
                lastMessageAt,
                lastReadSeq,
                otherUserId,
                lastMessage,
                name,
                creatorId,
                memberCount,
                person);
    }
}
