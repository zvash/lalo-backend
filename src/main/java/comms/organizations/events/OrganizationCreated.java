package comms.organizations.events;

import comms.shared.OrgId;
import comms.shared.UserId;
import java.util.Objects;

public record OrganizationCreated(OrgId orgId, UserId createdBy) {
    public OrganizationCreated {
        Objects.requireNonNull(orgId);
        Objects.requireNonNull(createdBy);
    }
}
