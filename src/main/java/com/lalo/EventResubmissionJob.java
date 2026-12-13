package com.lalo;

import net.javacrumbs.shedlock.core.LockAssert;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.springframework.modulith.events.FailedEventPublications;
import org.springframework.modulith.events.ResubmissionOptions;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * TRD 6.5: every minute, on one instance at a time, resubmit FAILED event publications.
 * The lock covers dispatch. Listeners can outlive it and must tolerate concurrent delivery.
 */
@Component
class EventResubmissionJob {
    static final String LOCK_NAME = "event-publication-resubmission";

    private final FailedEventPublications failed;
    private final ResubmissionOptions options;

    EventResubmissionJob(FailedEventPublications failed, EventResubmissionProperties properties) {
        this.failed = failed;
        this.options = properties.options();
    }

    @Scheduled(cron = "${lalo.events.resubmission.cron}")
    @SchedulerLock(
            name = LOCK_NAME,
            lockAtMostFor = "${lalo.events.resubmission.lock-at-most-for}",
            lockAtLeastFor = "${lalo.events.resubmission.lock-at-least-for}")
    public void resubmitFailedPublications() {
        LockAssert.assertLocked();
        failed.resubmit(options);
    }
}
