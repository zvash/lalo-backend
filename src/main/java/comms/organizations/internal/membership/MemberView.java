package comms.organizations.internal.membership;

import comms.organizations.events.MemberRole;
import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

public record MemberView(
        UUID userId,
        String username,
        @org.jspecify.annotations.Nullable String nickname,
        String email,
        MemberRole role,
        MemberStatus status,
        Instant joinedAt,
        @Nullable Instant endedAt) {
    @Override
    public String toString() {
        return "MemberView[<redacted>]";
    }
}
