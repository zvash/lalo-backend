package com.lalo.search.internal.index;

import com.lalo.chat.ExportedMessage;
import com.lalo.shared.OrgId;
import java.time.Instant;
import java.util.Objects;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import tools.jackson.databind.PropertyNamingStrategies;
import tools.jackson.databind.annotation.JsonNaming;

/** TRD 11.1. One live USER message. No participants (ADR-020). {@code version} serves reconciliation (Q4). */
@JsonNaming(PropertyNamingStrategies.SnakeCaseStrategy.class)
public record MessageDocument(
        UUID orgId,
        UUID conversationId,
        UUID senderId,
        String body,
        long seq,
        int version,
        Instant createdAt,
        @Nullable Instant editedAt)
        implements IndexDocument {
    public static MessageDocument of(OrgId org, ExportedMessage message) {
        return new MessageDocument(
                org.value(),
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
        return "MessageDocument[orgId=" + orgId + ", conversationId=" + conversationId + ", seq=" + seq + "]";
    }
}
