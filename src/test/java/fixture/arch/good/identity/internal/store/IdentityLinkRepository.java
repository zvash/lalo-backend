package fixture.arch.good.identity.internal.store;

import comms.shared.NotTenantScoped;
import java.util.UUID;

@NotTenantScoped(reason = "Identity links belong to user accounts.")
interface IdentityLinkRepository {
    UUID findUser(String subject);
}
