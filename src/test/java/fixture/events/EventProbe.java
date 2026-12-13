package fixture.events;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

public class EventProbe {
    private final ApplicationEventPublisher events;
    private final TransactionTemplate transactions;

    public EventProbe(ApplicationEventPublisher events, PlatformTransactionManager transactionManager) {
        this.events = events;
        this.transactions = new TransactionTemplate(transactionManager);
    }

    public void publish(Object event) {
        transactions.executeWithoutResult(status -> events.publishEvent(event));
    }

    public void publishAndRollBack(Object event) {
        transactions.executeWithoutResult(status -> {
            events.publishEvent(event);
            status.setRollbackOnly();
        });
    }
}
