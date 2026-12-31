package comms.realtime.internal.fanout;

import java.time.Instant;
import java.util.UUID;

public record MembershipFrame(UUID workspaceId, UUID eventId, Instant occurredAt, String reason) {
    public MembershipFrame {
        java.util.Objects.requireNonNull(workspaceId);
        java.util.Objects.requireNonNull(eventId);
        java.util.Objects.requireNonNull(occurredAt);
        if (reason != null
                && !java.util.Set.of("removed", "left", "accountDeleted").contains(reason))
            throw new IllegalArgumentException();
    }
}
