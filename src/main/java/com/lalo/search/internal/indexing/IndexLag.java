package com.lalo.search.internal.indexing;

import com.lalo.search.internal.index.IndexKind;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import org.springframework.stereotype.Component;

/** {@code lalo.search.index.lag} (TRD 15.2): stored change time to index acknowledgement, retries included. */
@Component
class IndexLag {
    private final MeterRegistry meters;
    private final Clock clock;

    IndexLag(MeterRegistry meters, Clock clock) {
        this.meters = meters;
        this.clock = clock;
    }

    void record(IndexKind kind, Instant changedAt) {
        var lag = Duration.between(changedAt, clock.instant());
        meters.timer("lalo.search.index.lag", "index", kind.key()).record(lag.isNegative() ? Duration.ZERO : lag);
    }
}
