package com.lalo.notifications.internal;

import io.micrometer.core.instrument.*;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.*;

@Component
class EmailMetrics {
    private final Counter sent, failed;

    EmailMetrics(MeterRegistry meters) {
        sent = meters.counter("lalo.email.sent", "template", "invitation");
        failed = meters.counter("lalo.email.failed", "template", "invitation");
    }

    void sentAfterCommit() {
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                sent.increment();
            }
        });
    }

    void failed() {
        failed.increment();
    }
}
