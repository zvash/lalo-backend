package com.lalo.organizations.events;

import com.lalo.shared.OrgId;
import java.util.Objects;

/** TRD 6.5. The grace period of a deleted organization ended. Each module purges its own data.
 *  Milestone 20 publishes it. Until then only Search listens (milestone 16). */
public record OrganizationDeleted(OrgId orgId) {
    public OrganizationDeleted {
        Objects.requireNonNull(orgId);
    }
}
