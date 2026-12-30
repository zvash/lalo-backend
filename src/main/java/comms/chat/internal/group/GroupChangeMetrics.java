package comms.chat.internal.group;

import io.micrometer.core.instrument.MeterRegistry;
import java.util.concurrent.TimeUnit;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.*;

@Component
record GroupChangeMetrics(MeterRegistry registry) {
    void track(String type) {
        track(type, System.nanoTime());
    }

    void track(String type, long start) {
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                registry.timer("comms.group.change", "type", type)
                        .record(System.nanoTime() - start, TimeUnit.NANOSECONDS);
            }
        });
    }
}
