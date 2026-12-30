package comms.search.internal.indexing;

import comms.search.internal.index.IndexKind;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import org.springframework.stereotype.Component;

/** {@code comms.search.index.lag} (TRD 15.2): stored change time to index acknowledgement, retries included. */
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
        meters.timer("comms.search.index.lag", "index", kind.key()).record(lag.isNegative() ? Duration.ZERO : lag);
    }
}
