package fixture.events;

import java.time.Instant;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;

public class EventRows {
    public record Row(String status, int attempts, Instant published, Instant lastResubmission) {}

    private final JdbcClient jdbc;

    public EventRows(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<Row> find(ProbeEvent event) {
        return jdbc.sql("""
                        select status, completion_attempts, publication_date, last_resubmission_date
                        from modulith.event_publication
                        where listener_id = :listener and serialized_event::jsonb ->> 'id' = :id
                        """)
                .param("listener", ProbeListener.ID)
                .param("id", event.id().toString())
                .query((rs, row) -> new Row(
                        rs.getString(1),
                        rs.getInt(2),
                        rs.getTimestamp(3).toInstant(),
                        rs.getTimestamp(4).toInstant()))
                .optional();
    }

    public long count(String listenerId) {
        return jdbc.sql("select count(*) from modulith.event_publication where listener_id = ?")
                .param(listenerId)
                .query(Long.class)
                .single();
    }

    public long countWithStatus(String listenerId, String status) {
        return jdbc.sql("select count(*) from modulith.event_publication where listener_id = ? and status = ?")
                .params(listenerId, status)
                .query(Long.class)
                .single();
    }

    /** Container reuse keeps rows between runs; tests remove only fixture rows. */
    public int deleteFixtureRows() {
        return jdbc.sql("delete from modulith.event_publication where listener_id like 'fixture.%'")
                .update();
    }
}
