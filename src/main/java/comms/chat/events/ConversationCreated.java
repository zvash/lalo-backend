package comms.chat.events;

import comms.shared.ConversationId;
import comms.shared.UserId;
import comms.shared.WorkspaceId;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import org.jspecify.annotations.Nullable;

public record ConversationCreated(
        ConversationId conversationId,
        WorkspaceId workspaceId,
        ConversationKind kind,
        @Nullable String name,
        UserId creatorId,
        List<UserId> memberIds,
        @Nullable SystemMessage systemMessage,
        @Nullable Instant createdAt) {
    public ConversationCreated(
            ConversationId conversationId,
            WorkspaceId workspaceId,
            ConversationKind kind,
            @Nullable String name,
            UserId creatorId,
            List<UserId> memberIds,
            @Nullable SystemMessage systemMessage) {
        this(conversationId, workspaceId, kind, name, creatorId, memberIds, systemMessage, null);
    }

    public ConversationCreated {
        Objects.requireNonNull(conversationId);
        Objects.requireNonNull(workspaceId);
        Objects.requireNonNull(kind);
        Objects.requireNonNull(creatorId);
        memberIds = List.copyOf(memberIds);
        if (kind == ConversationKind.GROUP) {
            if (name == null
                    || systemMessage == null
                    || systemMessage.type() != SystemEventType.GROUP_CREATED
                    || !creatorId.equals(systemMessage.actorId())
                    || !memberIds.contains(creatorId)
                    || !memberIds.stream()
                            .filter(id -> !id.equals(creatorId))
                            .toList()
                            .equals(systemMessage.userIds()))
                throw new IllegalArgumentException("Invalid group creation");
        } else if (name != null || systemMessage != null) throw new IllegalArgumentException("Unexpected group data");
    }

    @Override
    public String toString() {
        return "ConversationCreated[conversationId=" + conversationId.value() + ", kind=" + kind + ", name=<redacted>]";
    }
}
