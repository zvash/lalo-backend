package com.lalo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import fixture.time.MutableClock;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Duration;
import java.util.concurrent.TimeUnit;
import javax.sql.DataSource;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

@ExtendWith(OutputCaptureExtension.class)
class EventPublicationMetricsTests {
    private static final String WARNING = "Event publication metrics are unavailable";
    private final MutableClock clock = new MutableClock();
    private final SimpleMeterRegistry registry = new SimpleMeterRegistry();

    // Micrometer gauges hold weak references. Keep the binder alive as Spring does.
    private EventPublicationMetrics metrics;

    private void bind(DataSource source) {
        metrics = new EventPublicationMetrics(JdbcClient.create(source), clock, Duration.ofSeconds(10));
        metrics.bindTo(registry);
    }

    private double[] readings() {
        return new double[] {
            registry.get("lalo.events.failed").gauge().value(),
            registry.get("lalo.events.outstanding.age").timeGauge().value(TimeUnit.SECONDS),
            registry.get("lalo.events.attempts.max").gauge().value()
        };
    }

    @Test
    void refusedConnectionsGiveMissingReadingsAndLimitedSafeWarnings(CapturedOutput output) {
        bind(new DriverManagerDataSource("jdbc:postgresql://127.0.0.1:9/none"));
        for (int i = 0; i < 6; i++) {
            assertThat(readings()).containsExactly(Double.NaN, Double.NaN, Double.NaN);
            clock.advance(Duration.ofSeconds(10));
        }
        assertThat(output.getAll())
                .containsOnlyOnce(WARNING)
                .doesNotContain(
                        "select count", "event_publication", "jdbc:postgresql", "127.0.0.1", "Connection refused");
        readings();
        assertThat(output.getAll().lines().filter(line -> line.contains(WARNING)))
                .hasSize(2);
    }

    @Test
    void sharesOneQueryPerRefreshIncludingFailuresAndRecoversAtAttemptSix() throws SQLException {
        var source = mock(DataSource.class);
        var connection = mock(Connection.class);
        var statement = mock(PreparedStatement.class);
        var rows = mock(ResultSet.class);
        when(source.getConnection())
                .thenReturn(connection)
                .thenThrow(new SQLException("offline"))
                .thenReturn(connection);
        when(connection.prepareStatement(anyString())).thenReturn(statement);
        when(statement.executeQuery()).thenReturn(rows);
        when(rows.next()).thenReturn(true, false, true, false);
        when(rows.getTimestamp("oldest"))
                .thenReturn(Timestamp.from(clock.instant().minusMillis(1500)));
        when(rows.getLong("failed")).thenReturn(2L, 1L);
        when(rows.getLong("attempts")).thenReturn(5L, 6L);
        bind(source);
        assertThat(registry.getMeters())
                .hasSize(3)
                .allMatch(meter -> meter.getId().getTags().isEmpty());
        assertThat(readings()).containsExactly(2, 1.5, 5);
        clock.advance(Duration.ofSeconds(9));
        assertThat(readings()).containsExactly(2, 1.5, 5);
        verify(statement).executeQuery();

        clock.advance(Duration.ofSeconds(1));
        assertThat(readings()).containsExactly(Double.NaN, Double.NaN, Double.NaN);
        clock.advance(Duration.ofSeconds(9));
        assertThat(readings()).containsExactly(Double.NaN, Double.NaN, Double.NaN);
        verify(source, times(2)).getConnection();

        clock.advance(Duration.ofSeconds(1));
        assertThat(readings()).containsExactly(1, 21.5, 6);
        verify(statement, times(2)).executeQuery();
    }
}
