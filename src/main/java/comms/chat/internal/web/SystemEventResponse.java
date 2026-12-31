package comms.chat.internal.web;

import comms.chat.internal.group.SystemEvents;
import comms.shared.UserId;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

@io.swagger.v3.oas.annotations.media.Schema(requiredProperties = {"actorId", "name", "type", "userIds"})
record SystemEventResponse(
        @Schema(
                description = "groupCreated, membersAdded, memberRemoved, memberLeft, memberLeftWorkspace, "
                        + "creatorChanged or groupRenamed. Clients must accept new values.")
        String type,

        @Schema(types = {"string", "null"}) @Nullable UUID actorId,
        List<UUID> userIds,

        @Schema(
                types = {"string", "null"},
                description = "The new name. Only for groupRenamed.")
        @Nullable
        String name) {
    static @Nullable SystemEventResponse of(@Nullable String raw) {
        if (raw == null) return null;
        var s = SystemEvents.read(raw);
        return new SystemEventResponse(
                s.apiType(),
                s.actorId() == null ? null : s.actorId().value(),
                s.userIds().stream().map(UserId::value).toList(),
                s.name());
    }

    @Override
    public String toString() {
        return "SystemEventResponse[type=" + type + "]";
    }
}
