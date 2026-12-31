package comms.chat.events;

import comms.shared.ConversationId;
import comms.shared.UserId;
import comms.shared.WorkspaceId;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/** TRD 6.5. participantIds were read under the conversation lock.  */
public record MessageDeleted(
        UUID messageId,
        ConversationId conversationId,
        WorkspaceId workspaceId,
        long seq,
        int version,
        List<UserId> participantIds,
        Instant deletedAt) {
    public MessageDeleted {
        Objects.requireNonNull(messageId);
        Objects.requireNonNull(conversationId);
        Objects.requireNonNull(workspaceId);
        Objects.requireNonNull(deletedAt);
        if (seq < 1 || version < 2) throw new IllegalArgumentException("Expected a positive sequence and version >= 2");
        participantIds = List.copyOf(participantIds);
    }
}
