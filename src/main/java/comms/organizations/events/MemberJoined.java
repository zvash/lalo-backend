package comms.organizations.events;

import comms.shared.UserId;
import comms.shared.WorkspaceId;
import java.util.Objects;

public record MemberJoined(WorkspaceId workspaceId, UserId userId, MemberRole role) {
    public MemberJoined {
        Objects.requireNonNull(workspaceId);
        Objects.requireNonNull(userId);
        Objects.requireNonNull(role);
    }
}
