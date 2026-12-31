package comms.identity.spi;

import comms.shared.OrgId;
import comms.shared.UserId;
import comms.shared.WorkspaceId;
import java.util.Objects;
import java.util.Optional;

/** Organizations supplies current membership on every call. Never cache the answer. */
public interface MembershipProvider {
    /**
     * Empty when the organization does not exist, is hidden or the user never belonged to it.
     * An ended membership returns status LEFT or REMOVED.
     */
    Optional<Membership> findOrganization(OrgId orgId, UserId userId);

    Optional<Membership> findWorkspace(WorkspaceId workspaceId, UserId userId);

    record Membership(
            OrganizationRole role,
            MembershipStatus status,
            @org.jspecify.annotations.Nullable OrganizationRole workspaceRole,
            @org.jspecify.annotations.Nullable MembershipStatus workspaceStatus) {
        public Membership(OrganizationRole role, MembershipStatus status) {
            this(role, status, role, status);
        }

        public Membership {
            Objects.requireNonNull(role, "role");
            Objects.requireNonNull(status, "status");
        }
    }
}
