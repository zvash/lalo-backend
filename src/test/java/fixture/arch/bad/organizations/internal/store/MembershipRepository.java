package fixture.arch.bad.organizations.internal.store;

import comms.shared.NotTenantScoped;

interface MembershipRepository {
    @NotTenantScoped(reason = " ")
    void readAll();
}
