package comms.organizations.internal.web;

import comms.organizations.events.MemberRole;
import comms.organizations.internal.membership.MemberStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import org.jspecify.annotations.Nullable;

@io.swagger.v3.oas.annotations.media.Schema(requiredProperties = {"email", "endedAt", "joinedAt", "role", "status"})
record MemberDetailsResponse(
        MemberRole role,
        MemberStatus status,
        Instant joinedAt,
        @Schema(types = {"string", "null"}) @Nullable Instant endedAt,
        String email) {
    @Override
    public String toString() {
        return "MemberDetailsResponse[<redacted>]";
    }
}
