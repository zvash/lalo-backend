package comms.organizations.events;

import comms.shared.OrgId;
import comms.shared.UserId;
import java.util.Objects;

public record MemberJoined(OrgId orgId, UserId userId, MemberRole role) {
    public MemberJoined {
        Objects.requireNonNull(orgId);
        Objects.requireNonNull(userId);
        Objects.requireNonNull(role);
    }
}
