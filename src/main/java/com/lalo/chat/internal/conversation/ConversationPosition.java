package com.lalo.chat.internal.conversation;

import com.lalo.chat.events.ConversationKind;
import com.lalo.chat.internal.store.*;
import com.lalo.shared.*;
import java.time.Instant;
import java.util.*;
import org.jspecify.annotations.Nullable;
import org.springframework.transaction.annotation.*;

/** Q5. No nulls: JsonCursorCodec rejects them (F6). Without messages, lastMessageAt is the epoch. */
public record ConversationPosition(
        int version, String sort, UUID orgId, String kind, boolean hasMessages, Instant lastMessageAt, UUID id) {
    public ConversationPosition {
        if (version != 1 || !"lastMessageAtDesc".equals(sort)) throw new IllegalArgumentException();
        if (!Set.of("ALL", "DIRECT", "GROUP").contains(kind)) throw new IllegalArgumentException();
        Objects.requireNonNull(lastMessageAt);
        if (!hasMessages && !Instant.EPOCH.equals(lastMessageAt)) throw new IllegalArgumentException();
        Objects.requireNonNull(orgId);
        Objects.requireNonNull(id);
    }

    static ConversationPosition of(OrgId org, @Nullable ConversationKind kind, ConversationView v) {
        return new ConversationPosition(
                1,
                "lastMessageAtDesc",
                org.value(),
                kind == null ? "ALL" : kind.name(),
                v.lastMessageAt() != null,
                v.lastMessageAt() == null ? Instant.EPOCH : v.lastMessageAt(),
                v.id());
    }
}
