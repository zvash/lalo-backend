package com.lalo.identity.internal.audit;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;
import org.springframework.util.Assert;

@ConfigurationProperties("lalo.audit.partitions")
record AuditPartitionProperties(
        Duration lockAtMostFor,
        Duration lockAtLeastFor,
        @DefaultValue("10m") Duration refresh) {
    AuditPartitionProperties {
        Assert.isTrue(
                lockAtMostFor.isPositive()
                        && !lockAtLeastFor.isNegative()
                        && lockAtLeastFor.compareTo(lockAtMostFor) <= 0,
                "Invalid audit partition lock duration");
        Assert.isTrue(!refresh.isNegative(), "Invalid audit partition refresh interval");
    }
}
