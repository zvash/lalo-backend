package comms.organizations.events;

import comms.shared.WorkspaceId;
import java.util.Objects;

/** TRD 6.5. The grace period of a deleted organization ended. Each module purges its own data.
 *  Milestone 20 publishes it. Until then only Search listens (milestone 16). */
public record OrganizationDeleted(WorkspaceId workspaceId) {
    public OrganizationDeleted {
        Objects.requireNonNull(workspaceId);
    }
}
