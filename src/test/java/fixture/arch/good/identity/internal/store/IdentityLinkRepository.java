package fixture.arch.good.identity.internal.store;

import com.lalo.shared.NotTenantScoped;
import java.util.UUID;

@NotTenantScoped(reason = "Identity links belong to user accounts.")
interface IdentityLinkRepository {
    UUID findUser(String subject);
}
