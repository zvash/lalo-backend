package com.lalo.organizations.events;

import com.lalo.shared.OrgId;
import com.lalo.shared.UserId;
import java.util.Objects;

public record OrganizationCreated(OrgId orgId, UserId createdBy) {
    public OrganizationCreated {
        Objects.requireNonNull(orgId);
        Objects.requireNonNull(createdBy);
    }
}
