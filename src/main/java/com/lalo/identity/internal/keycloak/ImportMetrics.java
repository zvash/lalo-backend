package com.lalo.identity.internal.keycloak;

import com.lalo.identity.internal.store.EventCursorRepository;
import io.micrometer.core.instrument.*;
import java.time.Clock;
import java.time.Duration;
import java.util.concurrent.TimeUnit;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Component;

@Component
class ImportMetrics {
    private final EventCursorRepository cursors;
    private final Clock clock;
    private final MeterRegistry meters;

    ImportMetrics(EventCursorRepository cursors, Clock clock, MeterRegistry meters) {
        this.cursors = cursors;
        this.clock = clock;
        this.meters = meters;
        bindTo(meters);
    }

    private void bindTo(MeterRegistry registry) {
        for (var stream : EventStream.values()) {
            TimeGauge.builder("lalo.audit.import.lag", this, TimeUnit.SECONDS, m -> m.lag(stream))
                    .tag("source", stream.source)
                    .register(registry);
            registry.counter("lalo.audit.import.gaps", "source", stream.source);
        }
    }

    double lag(EventStream stream) {
        try {
            return cursors.through(stream.source)
                    .map(end ->
                            Math.max(0, Duration.between(end, clock.instant()).toMillis() / 1000.0))
                    .orElse(Double.NaN);
        } catch (DataAccessException e) {
            return Double.NaN;
        }
    }

    void gap(EventStream stream) {
        meters.counter("lalo.audit.import.gaps", "source", stream.source).increment();
        LoggerFactory.getLogger(getClass()).error("Keycloak history expired for {}", stream.source);
    }
}
