package com.lalo.identity.spi;

import com.lalo.shared.OrgId;
import com.lalo.shared.UserId;
import java.util.Objects;
import java.util.Optional;

/** Organizations supplies current membership on every call. Never cache the answer. */
public interface MembershipProvider {
    /**
     * Empty when the organization does not exist, is hidden or the user never belonged to it.
     * An ended membership returns status LEFT or REMOVED.
     */
    Optional<Membership> find(OrgId orgId, UserId userId);

    record Membership(OrganizationRole role, MembershipStatus status) {
        public Membership {
            Objects.requireNonNull(role, "role");
            Objects.requireNonNull(status, "status");
        }
    }
}
