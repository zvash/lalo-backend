package com.lalo.identity.internal.audit;

import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

@Component
public class AuditPartitionStartup {
    private final AuditPartitionJob job;

    AuditPartitionStartup(AuditPartitionJob job) {
        this.job = job;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void onReady() {
        job.maintain();
    }
}
