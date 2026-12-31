package comms.organizations.events;

import comms.shared.UserId;
import comms.shared.WorkspaceId;
import java.util.Objects;

public record MemberRoleChanged(WorkspaceId workspaceId, UserId userId, MemberRole oldRole, MemberRole newRole) {
    public MemberRoleChanged {
        Objects.requireNonNull(workspaceId);
        Objects.requireNonNull(userId);
        Objects.requireNonNull(oldRole);
        Objects.requireNonNull(newRole);
    }
}
