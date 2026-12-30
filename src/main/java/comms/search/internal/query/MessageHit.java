package comms.search.internal.query;

import comms.shared.ConversationId;
import comms.shared.UserId;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

public record MessageHit(
        UUID messageId,
        ConversationId conversationId,
        UserId senderId,
        long seq,
        Instant createdAt,
        @Nullable Instant editedAt,
        List<TextPart> snippet,
        MessageSortKey key) {
    @Override
    public String toString() {
        return "MessageHit[redacted]";
    }
}
