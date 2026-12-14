package com.lalo.identity.internal.keycloak;

import java.time.Clock;
import java.time.temporal.ChronoUnit;
import net.javacrumbs.shedlock.core.LockAssert;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class KeycloakEventImportJob {
    private final KeycloakEventImporter importer;
    private final Clock clock;

    KeycloakEventImportJob(KeycloakEventImporter importer, Clock clock) {
        this.importer = importer;
        this.clock = clock;
    }

    @Scheduled(cron = "${lalo.audit.import.cron}", zone = "UTC")
    @SchedulerLock(
            name = "keycloak-event-import",
            lockAtMostFor = "${lalo.audit.import.lock-at-most-for}",
            lockAtLeastFor = "${lalo.audit.import.lock-at-least-for}")
    public void run() {
        LockAssert.assertLocked();
        var end = clock.instant().truncatedTo(ChronoUnit.MILLIS);
        for (var stream : EventStream.values()) {
            try {
                importer.scan(stream, end);
            } catch (RuntimeException failure) {
                LoggerFactory.getLogger(getClass()).error("Keycloak scan failed for {}", stream.source, failure);
            }
        }
    }
}
