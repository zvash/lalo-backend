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

    static void requireWorkspaceRole(MemberRole role) {
        if (role == MemberRole.OWNER) throw new IllegalArgumentException("A workspace cannot have an Owner.");
    }
}
