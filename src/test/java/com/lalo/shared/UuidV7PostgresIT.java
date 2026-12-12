package com.lalo.shared;

import static org.assertj.core.api.Assertions.assertThat;

import com.lalo.PostgresTestConfiguration;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.convention.TestBean;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.util.IdGenerator;

@SpringBootTest
@Import(PostgresTestConfiguration.class)
class UuidV7PostgresIT {
    @Autowired
    JdbcClient jdbc;

    @Autowired
    IdGenerator ids;

    @MockitoBean
    JwtDecoder jwtDecoder;

    @TestBean
    Clock clock;

    static Clock clock() {
        return Clock.fixed(Instant.parse("2026-12-08T09:30:00.123Z"), ZoneOffset.UTC);
    }

    @Test
    void postgresReadsTheGeneratedUuidVersionAndTimestamp() {
        var id = ids.generateId();
        var result = jdbc.sql("select :id as id, uuid_extract_version(:id), uuid_extract_timestamp(:id)")
                .param("id", id)
                .query((row, index) -> new DecodedId(
                        row.getObject(1, UUID.class),
                        row.getInt(2),
                        row.getTimestamp(3).toInstant()))
                .single();

        assertThat(result).isEqualTo(new DecodedId(id, 7, clock.instant()));
    }

    private record DecodedId(UUID id, int version, Instant timestamp) {}
}
