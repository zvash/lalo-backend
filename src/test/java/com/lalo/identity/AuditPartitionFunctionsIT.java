package com.lalo.identity;

import static org.assertj.core.api.Assertions.*;

import com.lalo.PostgresTestConfiguration;
import fixture.db.OwnerJdbc;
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
class AuditPartitionFunctionsIT {
    @MockitoBean
    JwtDecoder jwtDecoder;

    @Autowired
    JdbcClient jdbc;

    @Autowired
    PostgreSQLContainer db;

    @Test
    void utcMonthsAndRepeat() {
        jdbc.sql("select iam.ensure_security_audit_partitions()")
                .query(Integer.class)
                .single();
        new OwnerJdbc(db).rollback(owner -> {
            owner.sql("set local time zone 'Asia/Tehran'").update();
            assertThat(owner.sql("select iam.ensure_security_audit_partitions()")
                            .query(Integer.class)
                            .single())
                    .isZero();
            for (int i = -1; i <= 3; i++) {
                String expected = OwnerJdbc.month(owner, i);
                for (int seconds : List.of(0, -1)) {
                    var table = owner.sql("""
insert into iam.security_audit_log(id,action,occurred_at)
values(uuidv7(),'SIGN_IN',(date_trunc('month',now() at time zone 'UTC')+make_interval(months=>?,secs=>?)) at time zone 'UTC')
returning tableoid::regclass::text
""")
                            .param(seconds == 0 ? i : i + 1)
                            .param(seconds)
                            .query(String.class)
                            .single();
                    assertThat(table).isEqualTo(expected);
                }
            }
        });
    }

    @Test
    void retentionAndBoundary() {
        new OwnerJdbc(db).rollback(owner -> {
            owner.sql("set local time zone 'UTC'").update();
            for (int n : List.of(-13, -12))
                owner.sql("select iam.create_security_audit_partition((now()+make_interval(months=>?))::date)")
                        .param(n)
                        .query(Boolean.class)
                        .single();
            owner.sql(
                            "create table iam.unrelated partition of iam.security_audit_log for values from ('1990-01-01') to ('1990-02-01')")
                    .update();
            owner.sql("select iam.drop_expired_security_audit_partitions()")
                    .query(Integer.class)
                    .single();
            assertThat(exists(owner, OwnerJdbc.month(owner, -13))).isFalse();
            assertThat(exists(owner, OwnerJdbc.month(owner, -12))).isTrue();
            for (int micros : List.of(-1, 0)) {
                assertThat(owner.sql("""
select iam.drop_security_audit_partitions_before(date_trunc('month',now()) - interval '11 months' + ? * interval '1 microsecond')
""").param(micros).query(Integer.class).single())
                        .isEqualTo(micros + 1);
            }
            assertThat(exists(owner, "iam.unrelated")).isTrue();
        });
    }

    @Test
    void refusesWrongBoundsAndUnattachedTables() {
        for (String ddl : List.of(
                "create table iam.security_audit_log_y1990m01 partition of iam.security_audit_log for values from ('1991-01-01') to ('1991-02-01')",
                "create table iam.security_audit_log_y1990m01(id int)")) {
            new OwnerJdbc(db).rollback(owner -> {
                owner.sql(ddl).update();
                String operation = ddl.contains("partition of")
                        ? "drop_expired_security_audit_partitions()"
                        : "create_security_audit_partition('1990-01-01')";
                assertThatThrownBy(() -> owner.sql("select iam." + operation)
                                .query(Object.class)
                                .single())
                        .hasStackTraceContaining("Unexpected security audit partition");
            });
        }
    }

    boolean exists(JdbcClient owner, String name) {
        return owner.sql("select to_regclass(?) is not null")
                .param(name)
                .query(Boolean.class)
                .single();
    }
}
