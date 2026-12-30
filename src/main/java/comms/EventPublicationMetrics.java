package comms;

import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import io.micrometer.core.instrument.TimeGauge;
import io.micrometer.core.instrument.binder.MeterBinder;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Component;

/** Each instance reads the whole registry. Use the maximum across replicas (TRD 15.2). */
@Component
class EventPublicationMetrics implements MeterBinder {
    private static final Logger LOG = LoggerFactory.getLogger(EventPublicationMetrics.class);
    private static final String QUERY = """
            select count(*) filter (where status = 'FAILED') as failed,
                   min(publication_date) as oldest,
                   coalesce(max(completion_attempts), 0) as attempts
            from modulith.event_publication
            where completion_date is null
            """;

    private final JdbcClient jdbc;
    private final Clock clock;
    private final Duration refresh;
    private Instant nextWarning = Instant.MIN;
    private Snapshot snapshot = Snapshot.NONE;

    EventPublicationMetrics(
            JdbcClient jdbc, Clock clock, @Value("${comms.events.metrics.refresh:10s}") Duration refresh) {
        this.jdbc = jdbc;
        this.clock = clock;
        if (refresh.isNegative()) {
            throw new IllegalArgumentException("comms.events.metrics.refresh must be zero or positive");
        }
        this.refresh = refresh;
    }

    @Override
    public void bindTo(MeterRegistry registry) {
        Gauge.builder("comms.events.failed", this, metrics -> metrics.current().failed())
                .description("Event publications in FAILED status in the Spring Modulith registry")
                .register(registry);
        Gauge.builder("comms.events.attempts.max", this, metrics -> metrics.current()
                        .attempts())
                .description("Highest attempt count for an outstanding publication")
                .register(registry);
        TimeGauge.builder("comms.events.outstanding.age", this, TimeUnit.SECONDS, metrics -> metrics.current()
                        .oldestAgeSeconds())
                .description("Age of the oldest event publication that is not completed")
                .register(registry);
    }

    /** One query for all three gauges, at most every {@code refresh}. NaN when the database cannot be read. */
    private synchronized Snapshot current() {
        var now = clock.instant();
        if (now.isBefore(snapshot.readAt().plus(refresh))) {
            return snapshot;
        }
        try {
            snapshot = jdbc.sql(QUERY)
                    .query((rs, row) -> {
                        var oldest = rs.getTimestamp("oldest");
                        long ageMillis = oldest == null
                                ? 0
                                : Duration.between(oldest.toInstant(), now).toMillis();
                        double age = Math.max(0, ageMillis) / 1000.0;
                        return new Snapshot(now, rs.getLong("failed"), age, rs.getLong("attempts"));
                    })
                    .single();
        } catch (DataAccessException e) {
            if (!now.isBefore(nextWarning)) {
                LOG.warn(
                        "Event publication metrics are unavailable ({})",
                        e.getClass().getSimpleName());
                nextWarning = now.plusSeconds(60);
            }
            snapshot = new Snapshot(now, Double.NaN, Double.NaN, Double.NaN);
        }
        return snapshot;
    }

    private record Snapshot(Instant readAt, double failed, double oldestAgeSeconds, double attempts) {
        static final Snapshot NONE = new Snapshot(Instant.MIN, Double.NaN, Double.NaN, Double.NaN);
    }
}
