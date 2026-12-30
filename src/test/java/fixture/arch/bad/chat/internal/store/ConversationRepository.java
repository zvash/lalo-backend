package fixture.arch.bad.chat.internal.store;

import comms.shared.NotTenantScoped;

@NotTenantScoped(reason = "Read all conversations.")
interface ConversationRepository {
    void readAll();
}
