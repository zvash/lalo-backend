package fixture.arch.bad.organizations.internal;

import com.lalo.identity.events.AccountProvisioned;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Async;
import org.springframework.transaction.event.TransactionalEventListener;

class DuplicateProvisioning {
    @Async
    @EventListener
    void asynchronous(AccountProvisioned event) {}

    @TransactionalEventListener
    void afterCommit(AccountProvisioned event) {}

    @EventListener
    void first(AccountProvisioned event) {}

    @EventListener(AccountProvisioned.class)
    void duplicate() {}
}
