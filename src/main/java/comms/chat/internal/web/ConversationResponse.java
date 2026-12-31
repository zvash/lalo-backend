package comms.chat.internal.web;

import comms.chat.events.ConversationKind;
import comms.chat.internal.conversation.ConversationView;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

@io.swagger.v3.oas.annotations.media.Schema(
        requiredProperties = {
            "createdAt",
            "creatorId",
            "id",
            "kind",
            "lastMessage",
            "lastMessageAt",
            "lastReadSeq",
            "lastSeq",
            "memberCount",
            "name",
            "otherUser",
            "otherUserId",
            "unreadCount"
        })
record ConversationResponse(
        UUID id,
        @Schema(types = {"string", "null"}) @Nullable String name,
        @Schema(types = {"string", "null"}) @Nullable UUID creatorId,
        int memberCount,
        ConversationKind kind,
        Instant createdAt,
        long lastSeq,
        @Schema(types = {"string", "null"}) @Nullable Instant lastMessageAt,
        long lastReadSeq,
        @Schema(types = {"string", "null"}) @Nullable UUID otherUserId,
        long unreadCount,
        @Nullable PersonResponse otherUser,
        @Nullable MessagePreviewResponse lastMessage) {
    @Override
    public String toString() {
        return "ConversationResponse[id=" + id + "]";
    }

    static ConversationResponse of(ConversationView view) {
        return new ConversationResponse(
                view.id(),
                view.name(),
                view.creatorId(),
                view.memberCount(),
                view.kind(),
                view.createdAt(),
                view.lastSeq(),
                view.lastMessageAt(),
                view.lastReadSeq(),
                view.otherUserId(),
                view.unreadCount(),
                view.otherUser() == null ? null : PersonResponse.of(view.otherUser()),
                view.lastMessage() == null ? null : MessagePreviewResponse.of(view.lastMessage()));
    }
}
