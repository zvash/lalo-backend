package comms.chat.internal.web;

import comms.chat.internal.message.MessageView;
import comms.chat.internal.message.MessageView.MessageKind;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

@io.swagger.v3.oas.annotations.media.Schema(
        requiredProperties = {
            "clientMessageId",
            "createdAt",
            "deletedAt",
            "editedAt",
            "id",
            "kind",
            "senderId",
            "seq",
            "system",
            "text",
            "version"
        })
record MessageResponse(
        UUID id,
        long seq,
        MessageKind kind,
        @Schema(types = {"string", "null"}) @Nullable UUID senderId,
        @Schema(types = {"string", "null"}) @Nullable UUID clientMessageId,
        @Schema(types = {"string", "null"}) @Nullable String text,
        int version,
        Instant createdAt,
        @Schema(types = {"string", "null"}) @Nullable Instant editedAt,
        @Schema(types = {"string", "null"}) @Nullable Instant deletedAt,
        @Nullable SystemEventResponse system) {
    static MessageResponse of(MessageView row) {
        return new MessageResponse(
                row.id(),
                row.seq(),
                row.kind(),
                row.senderId(),
                row.clientMessageId(),
                row.body(),
                row.version(),
                row.createdAt(),
                row.editedAt(),
                row.deletedAt(),
                SystemEventResponse.of(row.systemEvent()));
    }

    @Override
    public String toString() {
        return "MessageResponse[id=" + id + ", seq=" + seq + "]";
    }
}
