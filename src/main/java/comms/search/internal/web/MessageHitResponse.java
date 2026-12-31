package comms.search.internal.web;

import comms.search.internal.query.MessageHit;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

@io.swagger.v3.oas.annotations.media.Schema(
        requiredProperties = {"conversationId", "createdAt", "editedAt", "messageId", "senderId", "seq", "snippet"})
record MessageHitResponse(
        UUID messageId,
        UUID conversationId,
        long seq,
        UUID senderId,
        Instant createdAt,
        @Schema(types = {"string", "null"}) @Nullable Instant editedAt,

        @Schema(description = "About 120 characters of the message. Parts with match=true hold the search words.")
        List<TextPartResponse> snippet) {
    static MessageHitResponse of(MessageHit h) {
        return new MessageHitResponse(
                h.messageId(),
                h.conversationId().value(),
                h.seq(),
                h.senderId().value(),
                h.createdAt(),
                h.editedAt(),
                h.snippet().stream().map(TextPartResponse::of).toList());
    }

    @Override
    public String toString() {
        return "MessageHitResponse[redacted]";
    }
}
