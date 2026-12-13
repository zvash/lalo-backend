package com.lalo;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.modulith.events.ResubmissionOptions;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.scheduling.support.CronExpression;
import org.springframework.util.Assert;

@ConfigurationProperties("lalo.events.resubmission")
record EventResubmissionProperties(
        String cron, Duration minAge, int batchSize, int maxInFlight, Duration lockAtMostFor, Duration lockAtLeastFor) {

    EventResubmissionProperties {
        Assert.isTrue(
                Scheduled.CRON_DISABLED.equals(cron) || CronExpression.isValidExpression(cron),
                "Invalid lalo.events.resubmission.cron");
        Assert.isTrue(minAge != null && !minAge.isNegative(), "lalo.events.resubmission.min-age must not be negative");
        Assert.isTrue(batchSize > 0 && maxInFlight > 0, "batch-size and max-in-flight must be positive");
        Assert.isTrue(lockAtMostFor != null && lockAtMostFor.isPositive(), "lock-at-most-for must be positive");
        Assert.isTrue(
                lockAtLeastFor != null && !lockAtLeastFor.isNegative() && lockAtLeastFor.compareTo(lockAtMostFor) <= 0,
                "lock-at-least-for must be between zero and lock-at-most-for");
    }

    ResubmissionOptions options() {
        return ResubmissionOptions.defaults()
                .withMinAge(minAge)
                .withBatchSize(batchSize)
                .withMaxInFlight(maxInFlight);
    }
}
