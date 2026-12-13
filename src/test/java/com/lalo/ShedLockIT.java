package com.lalo;

import static org.assertj.core.api.Assertions.assertThat;

import com.zaxxer.hikari.HikariDataSource;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import net.javacrumbs.shedlock.core.LockConfiguration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.testcontainers.postgresql.PostgreSQLContainer;

@SpringBootTest
@Import(PostgresTestConfiguration.class)
class ShedLockIT {

    @MockitoBean
    JwtDecoder jwtDecoder;

    @Autowired
    PostgreSQLContainer postgres;

    @Autowired
    JdbcClient jdbc;

    @Autowired
    SchedulingConfiguration scheduling;

    @ParameterizedTest
    @CsvSource({"UTC,Asia/Tehran", "Asia/Tehran,UTC"})
    void contenderCanAcquireOnlyAfterRelease(String holderZone, String contenderZone) {
        try (var first = pool(holderZone);
                var second = pool(contenderZone)) {
            var holder = scheduling.lockProvider(first);
            var contender = scheduling.lockProvider(second);
            // A slow application clock would make this lease expire immediately without database time.
            var lock = new LockConfiguration(
                    Instant.now().minusSeconds(120),
                    "probe-" + UUID.randomUUID(),
                    Duration.ofSeconds(30),
                    Duration.ZERO);

            var held = holder.lock(lock).orElseThrow();
            try {
                assertThat(contender.lock(lock)).isEmpty();
            } finally {
                held.unlock();
            }
            contender.lock(lock).orElseThrow().unlock();
        }
    }

    private HikariDataSource pool(String timeZone) {
        var pool = new HikariDataSource();
        pool.setMaximumPoolSize(1);
        pool.setJdbcUrl(postgres.getJdbcUrl());
        pool.setUsername("lalo_app");
        pool.setPassword("local-app");
        pool.setConnectionInitSql("SET TIME ZONE '" + timeZone + "'");
        return pool;
    }

    @Test
    void flywayRoleOwnsTheTable() {
        assertThat(jdbc.sql("select tableowner from pg_tables where schemaname = 'platform' and tablename = 'shedlock'")
                        .query(String.class)
                        .single())
                .isEqualTo("lalo_owner");
    }

    @ParameterizedTest
    @CsvSource({
        "SELECT,true",
        "INSERT,true",
        "UPDATE,true",
        "DELETE,false",
        "TRUNCATE,false",
        "REFERENCES,false",
        "TRIGGER,false",
        "MAINTAIN,false"
    })
    void appHasOnlyLeasePrivileges(String privilege, boolean allowed) {
        assertThat(jdbc.sql("select has_table_privilege('lalo_app', 'platform.shedlock', ?)")
                        .param(privilege)
                        .query(Boolean.class)
                        .single())
                .isEqualTo(allowed);
    }
}
