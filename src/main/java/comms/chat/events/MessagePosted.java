package comms.chat.events;

import comms.shared.ConversationId;
import comms.shared.UserId;
import comms.shared.WorkspaceId;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

/** TRD 6.5. participantIds were read under the conversation lock. Never log the body. */
public record MessagePosted(
        UUID messageId,
        ConversationId conversationId,
        WorkspaceId workspaceId,
        long seq,
        int version,
        UserId senderId,
        List<UserId> participantIds,
        String body,
        Instant createdAt) {
    public MessagePosted {
        Objects.requireNonNull(messageId);
        Objects.requireNonNull(conversationId);
        Objects.requireNonNull(workspaceId);
        Objects.requireNonNull(senderId);
        Objects.requireNonNull(body);
        Objects.requireNonNull(createdAt);
        if (seq < 1 || version < 1) throw new IllegalArgumentException("Sequence and version must be positive");
        participantIds = List.copyOf(participantIds);
        if (!participantIds.contains(senderId))
            throw new IllegalArgumentException("Participants must include the sender");
    }

    @Override
    public String toString() {
        return "MessagePosted[messageId=" + messageId + ", conversationId=" + conversationId.value() + ", workspaceId="
                + workspaceId.value() + ", seq=" + seq + ", version=" + version + ", participants="
                + participantIds.size()
                + ", body=<redacted>]";
    }
}
