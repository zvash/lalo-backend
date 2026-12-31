package comms.organizations.internal.membership;

import comms.organizations.events.MemberRole;
import comms.shared.ApiException;
import comms.shared.CommonErrorCode;
import comms.shared.UserId;

final class MembershipRules {
    private MembershipRules() {}

    static void rejectSelfRemoval(UserId caller, UserId target) {
        if (caller.equals(target)) throw new ApiException(CommonErrorCode.CANNOT_REMOVE_SELF);
    }

    static void requireManager(comms.identity.spi.MembershipProvider.Membership row) {
        boolean organizationAdmin = row.role() == comms.identity.spi.OrganizationRole.OWNER
                || row.role() == comms.identity.spi.OrganizationRole.ADMIN;
        boolean workspaceAdmin = row.workspaceStatus() == comms.identity.spi.MembershipStatus.ACTIVE
                && row.workspaceRole() == comms.identity.spi.OrganizationRole.ADMIN;
        if (row.status() != comms.identity.spi.MembershipStatus.ACTIVE || !(organizationAdmin || workspaceAdmin))
            throw new ApiException(CommonErrorCode.FORBIDDEN);
    }

    static void requireWorkspaceRole(MemberRole role) {
        if (role == MemberRole.OWNER) throw new IllegalArgumentException("A workspace cannot have an Owner.");
    }
}
