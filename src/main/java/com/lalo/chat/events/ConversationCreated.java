package com.lalo.chat.events;

import com.lalo.shared.ConversationId;
import com.lalo.shared.OrgId;
import com.lalo.shared.UserId;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import org.jspecify.annotations.Nullable;

public record ConversationCreated(
        ConversationId conversationId,
        OrgId orgId,
        ConversationKind kind,
        @Nullable String name,
        UserId creatorId,
        List<UserId> memberIds,
        @Nullable SystemMessage systemMessage,
        @Nullable Instant createdAt) {
    public ConversationCreated(
            ConversationId conversationId,
            OrgId orgId,
            ConversationKind kind,
            @Nullable String name,
            UserId creatorId,
            List<UserId> memberIds,
            @Nullable SystemMessage systemMessage) {
        this(conversationId, orgId, kind, name, creatorId, memberIds, systemMessage, null);
    }

    public ConversationCreated {
        Objects.requireNonNull(conversationId);
        Objects.requireNonNull(orgId);
        Objects.requireNonNull(kind);
        Objects.requireNonNull(creatorId);
        memberIds = List.copyOf(memberIds);
    }

    @Override
    public String toString() {
        return "ConversationCreated[conversationId=" + conversationId.value() + ", kind=" + kind + ", name=<redacted>]";
    }
}
