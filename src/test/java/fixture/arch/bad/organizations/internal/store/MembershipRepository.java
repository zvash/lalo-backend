package fixture.arch.bad.organizations.internal.store;

import com.lalo.shared.NotTenantScoped;

interface MembershipRepository {
    @NotTenantScoped(reason = " ")
    void readAll();
}
