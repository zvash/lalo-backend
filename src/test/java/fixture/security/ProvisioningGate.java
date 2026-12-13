package fixture.security;

import com.lalo.identity.events.AccountProvisioned;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.atomic.AtomicReference;
import org.springframework.context.event.EventListener;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

public class ProvisioningGate {
    private final ConcurrentLinkedQueue<AccountProvisioned> events = new ConcurrentLinkedQueue<>();
    private final AtomicReference<Runnable> next = new AtomicReference<>();

    public long count(String email) {
        return events.stream().filter(event -> event.email().equals(email)).count();
    }

    public void beforeNextCommit(Runnable action) {
        next.set(action);
    }

    @EventListener
    void published(AccountProvisioned event) {
        events.add(event);
        var action = next.getAndSet(null);
        if (action != null) {
            // Hold the transaction after all synchronous listeners have run, regardless of listener order.
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void beforeCommit(boolean readOnly) {
                    action.run();
                }
            });
        }
    }
}
