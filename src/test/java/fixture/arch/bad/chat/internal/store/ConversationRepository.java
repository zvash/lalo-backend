package fixture.arch.bad.chat.internal.store;

import com.lalo.shared.NotTenantScoped;

@NotTenantScoped(reason = "Read all conversations.")
interface ConversationRepository {
    void readAll();
}
