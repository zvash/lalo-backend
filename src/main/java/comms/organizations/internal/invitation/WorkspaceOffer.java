package comms.organizations.internal.invitation;

import comms.shared.WorkspaceId;
import java.util.Objects;

public record WorkspaceOffer(WorkspaceId workspaceId, InvitationRole role) {
    public WorkspaceOffer {
        Objects.requireNonNull(workspaceId);
        Objects.requireNonNull(role);
    }
}
