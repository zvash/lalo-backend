package comms.chat.events;

import comms.shared.ConversationId;
import comms.shared.UserId;
import comms.shared.WorkspaceId;
import java.util.Objects;

/** Only the reader's devices may receive this position. */
public record ConversationRead(
        ConversationId conversationId, WorkspaceId workspaceId, UserId userId, long lastReadSeq) {
    public ConversationRead {
        Objects.requireNonNull(conversationId);
        Objects.requireNonNull(workspaceId);
        Objects.requireNonNull(userId);
        if (lastReadSeq < 0) throw new IllegalArgumentException("Invalid read position");
    }
}
