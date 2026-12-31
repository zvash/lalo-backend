package comms.organizations.events;

import comms.shared.UserId;
import comms.shared.WorkspaceId;
import java.util.Objects;

public record MemberRemoved(WorkspaceId workspaceId, UserId userId, RemovalReason reason) {
    public MemberRemoved {
        Objects.requireNonNull(workspaceId);
        Objects.requireNonNull(userId);
        Objects.requireNonNull(reason);
    }
}
