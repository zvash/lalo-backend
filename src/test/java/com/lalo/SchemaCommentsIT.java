package com.lalo;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

@SpringBootTest
@Import(PostgresTestConfiguration.class)
class SchemaCommentsIT {

    @MockitoBean
    JwtDecoder jwtDecoder;

    @Autowired
    JdbcClient jdbc;

    @Test
    void allApplicationTablesColumnsConstraintsIndexesAndPoliciesHaveComments() {
        checkComments(jdbc);
    }

    static void checkComments(JdbcClient jdbc) {
        var missing = jdbc.sql("""
                with tables as (
                    select c.oid, c.oid::regclass as name
                    from pg_class c join pg_namespace n on n.oid = c.relnamespace
                    where n.nspname in ('iam', 'org', 'chat', 'search', 'notify', 'modulith', 'platform')
                      and c.relkind in ('r', 'p')
                      and not (n.nspname = 'platform' and c.relname = 'flyway_schema_history')
                )
                select 'table ' || name from tables
                where obj_description(oid, 'pg_class') is null
                union all
                select 'column ' || t.name || '.' || a.attname
                from tables t join pg_attribute a on a.attrelid = t.oid
                where a.attnum > 0 and not a.attisdropped and col_description(t.oid, a.attnum) is null
                union all
                select 'constraint ' || t.name || '.' || c.conname
                from tables t join pg_constraint c on c.conrelid = t.oid
                where obj_description(c.oid, 'pg_constraint') is null
                union all
                select 'index ' || i.indexrelid::regclass
                from tables t join pg_index i on i.indrelid = t.oid
                where obj_description(i.indexrelid, 'pg_class') is null
                union all
                select 'policy ' || t.name || '.' || p.polname
                from tables t join pg_policy p on p.polrelid = t.oid
                where obj_description(p.oid, 'pg_policy') is null
                order by 1
                """).query(String.class).list();
        assertThat(missing).as("Objects without comments").isEmpty();
    }
}
