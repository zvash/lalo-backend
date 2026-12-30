package comms.organizations.events;

import comms.shared.OrgId;
import comms.shared.UserId;
import java.util.Objects;

public record MemberRoleChanged(OrgId orgId, UserId userId, MemberRole oldRole, MemberRole newRole) {
    public MemberRoleChanged {
        Objects.requireNonNull(orgId);
        Objects.requireNonNull(userId);
        Objects.requireNonNull(oldRole);
        Objects.requireNonNull(newRole);
    }
}
