package com.lalo.identity.internal.audit;

import com.lalo.identity.internal.store.AuditPartitions;
import net.javacrumbs.shedlock.core.LockAssert;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class AuditPartitionJob {
    static final String LOCK_NAME = "security-audit-partitions";
    private static final Logger log = LoggerFactory.getLogger(AuditPartitionJob.class);
    private final AuditPartitions partitions;

    AuditPartitionJob(AuditPartitions partitions) {
        this.partitions = partitions;
    }

    @Scheduled(cron = "${lalo.audit.partitions.cron}", zone = "UTC")
    @SchedulerLock(
            name = LOCK_NAME,
            lockAtMostFor = "${lalo.audit.partitions.lock-at-most-for}",
            lockAtLeastFor = "${lalo.audit.partitions.lock-at-least-for}")
    public void maintain() {
        LockAssert.assertLocked();
        int created = partitions.ensure();
        int dropped = partitions.dropExpired();
        log.info("Security audit partitions: {} created, {} dropped", created, dropped);
    }
}
