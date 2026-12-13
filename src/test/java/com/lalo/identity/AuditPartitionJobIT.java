package com.lalo.identity;

import static org.assertj.core.api.Assertions.*;

import com.lalo.PostgresTestConfiguration;
import com.lalo.identity.internal.audit.AuditPartitionJob;
import com.lalo.identity.internal.audit.AuditPartitionStartup;
import fixture.db.OwnerJdbc;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.testcontainers.postgresql.PostgreSQLContainer;

@SpringBootTest
@Import(PostgresTestConfiguration.class)
class AuditPartitionJobIT {
    @MockitoBean
    JwtDecoder jwtDecoder;

    @Autowired
    JdbcClient jdbc;

    @Autowired
    PostgreSQLContainer db;

    @Autowired
    AuditPartitionJob job;

    @Autowired
    AuditPartitionStartup startup;

    @Autowired
    MeterRegistry meters;

    @Test
    void startupAndJobRepairCoverage() {
        var gauge = meters.get("lalo.audit.partitions.ahead").gauge();
        var owner = new OwnerJdbc(db).client();
        assertThat(gauge.value()).isEqualTo(3);
        for (var run : List.<Runnable>of(job::maintain, startup::onReady)) {
            var table = OwnerJdbc.month(owner, 3);
            assertThat(owner.sql("select count(*) from " + table)
                            .query(Integer.class)
                            .single())
                    .isZero();
            owner.sql("drop table " + table).update();
            try {
                assertThat(gauge.value()).isEqualTo(2);
                run.run();
                assertThat(gauge.value()).isEqualTo(3);
                assertThat(jdbc.sql("select count(*) from platform.shedlock where name='security-audit-partitions'")
                                .query(Integer.class)
                                .single())
                        .isOne();
            } finally {
                jdbc.sql("select iam.ensure_security_audit_partitions()")
                        .query(Integer.class)
                        .single();
            }
        }
    }
}
