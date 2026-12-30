package fixture.arch.good.organizations.internal.store;

import comms.shared.NotTenantScoped;
import comms.shared.OrgId;
import comms.shared.UserId;
import java.util.List;

interface MembershipRepository {
    @NotTenantScoped(reason = "A user can list their active organizations.")
    List<OrgId> activeOrganizations(UserId user);
}
