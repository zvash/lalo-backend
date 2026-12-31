package comms.chat.internal.web;

import comms.chat.internal.conversation.*;
import comms.chat.internal.message.MessageView.MessageKind;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

@io.swagger.v3.oas.annotations.media.Schema(
        requiredProperties = {
            "createdAt",
            "deletedAt",
            "editedAt",
            "id",
            "kind",
            "senderId",
            "seq",
            "system",
            "text",
            "textTruncated",
            "version"
        })
record MessagePreviewResponse(
        UUID id,
        long seq,
        MessageKind kind,
        @Schema(types = {"string", "null"}) @Nullable UUID senderId,
        int version,

        @Schema(
                types = {"string", "null"},
                description = "Null for a deleted message.")
        @Nullable
        String text,

        boolean textTruncated,
        Instant createdAt,
        @Schema(types = {"string", "null"}) @Nullable Instant editedAt,
        @Schema(types = {"string", "null"}) @Nullable Instant deletedAt,
        @Nullable SystemEventResponse system) {
    static MessagePreviewResponse of(LastMessage m) {
        var cut = m.lastText() == null ? null : PreviewText.of(m.lastText());
        return new MessagePreviewResponse(
                m.lastId(),
                m.lastMessageSeq(),
                m.lastKind(),
                m.lastSenderId(),
                m.lastVersion(),
                cut == null ? null : cut.text(),
                cut != null && cut.truncated(),
                m.lastCreatedAt(),
                m.lastEditedAt(),
                m.lastDeletedAt(),
                SystemEventResponse.of(m.lastSystemEvent()));
    }

    @Override
    public String toString() {
        return "MessagePreviewResponse[id=" + id + "]";
    }
}
