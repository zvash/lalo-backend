package comms.organizations.internal.membership;

import comms.organizations.events.MemberRole;
import comms.organizations.internal.OrganizationsErrorCode;
import comms.shared.ApiException;
import comms.shared.CommonErrorCode;
import comms.shared.UserId;
import java.util.Map;

final class MembershipRules {
    private MembershipRules() {}

    static boolean roleChange(MemberRole current, MemberRole next, long owners) {
        if (current == next) return false;
        requireRemainingOwner(current, owners);
        return true;
    }

    static void rejectSelfRemoval(UserId caller, UserId target) {
        if (caller.equals(target)) throw new ApiException(CommonErrorCode.CANNOT_REMOVE_SELF);
    }

    static void requireRemainingOwner(MemberRole role, long owners) {
        if (role == MemberRole.OWNER && owners <= 1)
            throw new ApiException(
                    OrganizationsErrorCode.LAST_OWNER, "Make another member an Owner first.", Map.of(), null);
    }
}
