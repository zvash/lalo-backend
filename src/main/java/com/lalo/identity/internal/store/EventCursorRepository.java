package com.lalo.identity.internal.store;

import com.lalo.shared.NotTenantScoped;
import java.time.*;
import java.util.Optional;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
@NotTenantScoped(reason = "Keycloak streams cover the whole realm.")
public class EventCursorRepository {
    private final JdbcClient jdbc;

    EventCursorRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<Instant> through(String source) {
        return jdbc.sql("select scanned_through from iam.keycloak_event_cursor where source=?")
                .param(source)
                .query(OffsetDateTime.class)
                .optional()
                .map(OffsetDateTime::toInstant);
    }

    public void advance(String source, Instant end) {
        jdbc.sql("""
                insert into iam.keycloak_event_cursor(source, scanned_through) values (?,?)
                on conflict(source) do update set scanned_through=excluded.scanned_through, updated_at=now()
                where iam.keycloak_event_cursor.scanned_through<excluded.scanned_through
                """).params(source, end.atOffset(ZoneOffset.UTC)).update();
    }
}
