package comms.chat.internal.conversation;

import comms.chat.events.ConversationKind;
import comms.chat.internal.store.*;
import comms.shared.*;
import java.time.Instant;
import java.util.*;
import org.jspecify.annotations.Nullable;
import org.springframework.transaction.annotation.*;

/** Q5. No nulls: JsonCursorCodec rejects them (F6). Without messages, lastMessageAt is the epoch. */
public record ConversationPosition(
        int version, String sort, UUID workspaceId, String kind, boolean hasMessages, Instant lastMessageAt, UUID id) {
    public ConversationPosition {
        if (version != 1 || !"lastMessageAtDesc".equals(sort)) throw new IllegalArgumentException();
        if (!Set.of("ALL", "DIRECT", "GROUP").contains(kind)) throw new IllegalArgumentException();
        Objects.requireNonNull(lastMessageAt);
        if (!hasMessages && !Instant.EPOCH.equals(lastMessageAt)) throw new IllegalArgumentException();
        Objects.requireNonNull(workspaceId);
        Objects.requireNonNull(id);
    }

    static ConversationPosition of(WorkspaceId workspace, @Nullable ConversationKind kind, ConversationView v) {
        return new ConversationPosition(
                1,
                "lastMessageAtDesc",
                workspace.value(),
                kind == null ? "ALL" : kind.name(),
                v.lastMessageAt() != null,
                v.lastMessageAt() == null ? Instant.EPOCH : v.lastMessageAt(),
                v.id());
    }
}
