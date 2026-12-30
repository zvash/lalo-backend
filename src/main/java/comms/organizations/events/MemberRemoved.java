package comms.organizations.events;

import comms.shared.OrgId;
import comms.shared.UserId;
import java.util.Objects;

public record MemberRemoved(OrgId orgId, UserId userId, RemovalReason reason) {
    public MemberRemoved {
        Objects.requireNonNull(orgId);
        Objects.requireNonNull(userId);
        Objects.requireNonNull(reason);
    }
}
