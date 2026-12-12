package fixture.arch.good.organizations.internal.store;

import com.lalo.shared.NotTenantScoped;
import com.lalo.shared.OrgId;
import com.lalo.shared.UserId;
import java.util.List;

interface MembershipRepository {
    @NotTenantScoped(reason = "A user can list their active organizations.")
    List<OrgId> activeOrganizations(UserId user);
}
