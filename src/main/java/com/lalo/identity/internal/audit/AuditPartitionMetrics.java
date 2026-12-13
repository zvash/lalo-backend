package com.lalo.identity.internal.audit;

import com.lalo.identity.internal.store.AuditPartitions;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.binder.MeterBinder;
import java.time.*;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Component;

@Component
@EnableConfigurationProperties(AuditPartitionProperties.class)
class AuditPartitionMetrics implements MeterBinder {
    private final AuditPartitions partitions;
    private final Duration refresh;
    private final Clock clock;
    private Instant nextRead = Instant.MIN;
    private double cached = Double.NaN;

    AuditPartitionMetrics(AuditPartitions partitions, AuditPartitionProperties properties, Clock clock) {
        this.partitions = partitions;
        this.clock = clock;
        this.refresh = properties.refresh();
    }

    @Override
    public void bindTo(MeterRegistry registry) {
        Gauge.builder("lalo.audit.partitions.ahead", this, AuditPartitionMetrics::current)
                .description("Consecutive complete UTC months after this month")
                .register(registry);
    }

    synchronized double current() {
        var now = clock.instant();
        if (now.isBefore(nextRead)) return cached;
        try {
            cached = partitions.ahead();
        } catch (DataAccessException failure) {
            cached = Double.NaN;
            LoggerFactory.getLogger(getClass()).warn("Audit partition coverage is unavailable");
        }
        nextRead = now.plus(refresh);
        return cached;
    }
}
