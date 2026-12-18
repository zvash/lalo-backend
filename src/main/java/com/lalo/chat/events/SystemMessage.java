package com.lalo.chat.events;

import com.lalo.shared.UserId;
import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

public record SystemMessage(
        UUID messageId,
        long seq,
        SystemEventType type,
        @Nullable UserId actorId,
        List<UserId> userIds,
        @Nullable String name,
        Instant createdAt) {
    public SystemMessage {
        Objects.requireNonNull(messageId);
        Objects.requireNonNull(type);
        Objects.requireNonNull(createdAt);
        if (seq < 1) throw new IllegalArgumentException("Sequence must be positive");
        userIds = List.copyOf(userIds);
        if ((type == SystemEventType.GROUP_RENAMED) != (name != null))
            throw new IllegalArgumentException("Only a rename stores a name");
    }

    @Override
    public String toString() {
        return "SystemMessage[messageId=" + messageId + ", type=" + type + ", name=<redacted>]";
    }
}
