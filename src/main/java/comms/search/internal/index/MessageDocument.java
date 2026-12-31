package comms.search.internal.index;

import comms.chat.ExportedMessage;
import comms.shared.WorkspaceId;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import tools.jackson.databind.PropertyNamingStrategies;
import tools.jackson.databind.annotation.JsonNaming;

/** TRD 11.1. One live USER message. No participants (ADR-020). {@code version} serves reconciliation (Q4). */
@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
public record MessageDocument(
        UUID workspaceId,
        UUID conversationId,
        UUID senderId,
        String body,
        long seq,
        int version,
        Instant createdAt,
        @Nullable Instant editedAt)
        implements IndexDocument {
    public static MessageDocument of(WorkspaceId workspace, ExportedMessage message) {
        return new MessageDocument(
                workspace.value(),
                message.conversationId().value(),
                message.senderId().value(),
                Objects.requireNonNull(message.body(), "body"),
                message.seq(),
                message.version(),
                message.createdAt(),
                message.editedAt());
    }

    @Override
    public String toString() {
        return "MessageDocument[workspaceId=" + workspaceId + ", conversationId=" + conversationId + ", seq=" + seq
                + "]";
    }
}
