package comms.chat.events;

import comms.shared.ConversationId;
import comms.shared.UserId;
import comms.shared.WorkspaceId;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/** TRD 6.5. participantIds were read under the conversation lock. Never log the body. */
public record MessageEdited(
        UUID messageId,
        ConversationId conversationId,
        WorkspaceId workspaceId,
        long seq,
        int version,
        List<UserId> participantIds,
        String body,
        Instant editedAt) {
    public MessageEdited {
        Objects.requireNonNull(messageId);
        Objects.requireNonNull(conversationId);
        Objects.requireNonNull(workspaceId);
        Objects.requireNonNull(body);
        Objects.requireNonNull(editedAt);
        if (seq < 1 || version < 2) throw new IllegalArgumentException("Expected a positive sequence and version >= 2");
        participantIds = List.copyOf(participantIds);
    }

    @Override
    public String toString() {
        return "MessageEdited[messageId=" + messageId + ", conversationId=" + conversationId.value() + ", workspaceId="
                + workspaceId.value() + ", seq=" + seq + ", version=" + version + ", participants="
                + participantIds.size()
                + ", body=<redacted>]";
    }
}
