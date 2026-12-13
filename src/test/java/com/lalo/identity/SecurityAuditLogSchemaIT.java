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

@SpringBootTest
@Import(PostgresTestConfiguration.class)
class SecurityAuditLogSchemaIT {
    @MockitoBean
    JwtDecoder jwtDecoder;

    @Autowired
    JdbcClient jdbc;

    static final String PARENT = "iam.security_audit_log";

    @Test
    void ownershipAndPrivileges() {
        var tables = jdbc.sql("select relid::regclass::text from pg_partition_tree('iam.security_audit_log')")
                .query(String.class)
                .list();
        assertThat(tables).contains(PARENT).hasSizeGreaterThanOrEqualTo(6);
        for (var table : tables) {
            assertThat(jdbc.sql("select pg_get_userbyid(relowner) from pg_class where oid=?::regclass")
                            .param(table)
                            .query(String.class)
                            .single())
                    .isEqualTo("lalo_owner");
            var privileges = jdbc.sql("""
select privilege from unnest(array['SELECT','INSERT','UPDATE','DELETE','TRUNCATE','REFERENCES','TRIGGER','MAINTAIN']) privilege
where has_table_privilege('lalo_app',?,privilege)
""").param(table).query(String.class).list();
            if (table.equals(PARENT)) assertThat(privileges).containsExactly("SELECT", "INSERT");
            else assertThat(privileges).isEmpty();
        }
        var functions = jdbc.sql("""
select proname,pg_get_userbyid(proowner) as owner,prosecdef,array_to_string(proconfig,'|') as settings,
has_function_privilege('lalo_app',p.oid,'execute') as app,
exists(select from aclexplode(coalesce(proacl,acldefault('f',proowner))) where grantee=0) as pub
from pg_proc p where pronamespace='iam'::regnamespace and proname like '%security_audit_%'
""").query().listOfRows();
        assertThat(functions).hasSize(6);
        for (var fn : functions) {
            boolean wrapper = Set.of("ensure_security_audit_partitions", "drop_expired_security_audit_partitions")
                    .contains(fn.get("proname"));
            assertThat(fn)
                    .containsEntry("owner", "lalo_owner")
                    .containsEntry("pub", false)
                    .containsEntry("app", wrapper)
                    .containsEntry("prosecdef", wrapper);
            assertThat(fn.get("settings").toString())
                    .contains("search_path=pg_catalog, pg_temp", "TimeZone=UTC", "lock_timeout=5s");
        }
    }

    @Test
    void appendOnly() {
        var id = jdbc.sql("insert into iam.security_audit_log(id, action) values(uuidv7(),'SIGN_IN') returning id")
                .query(UUID.class)
                .single();
        assertThat(jdbc.sql("select id from iam.security_audit_log where id=?")
                        .param(id)
                        .query(UUID.class)
                        .single())
                .isEqualTo(id);
        var child = OwnerJdbc.month(jdbc, 0);
        for (var table : List.of(PARENT, child)) {
            denied("update " + table + " set action='SIGN_IN' where false");
            denied("delete from " + table + " where false");
            denied("truncate " + table);
        }
        denied("drop table " + child);
        denied("create table iam.x(id int)");
        denied("select * from " + child);
        denied("insert into " + child + "(id,action) values(uuidv7(),'SIGN_IN')");
    }

    @Test
    void noDefaultOrDuplicateImports() {
        var id = UUID.randomUUID();
        fails(
                "insert into iam.security_audit_log(id,action,occurred_at) values('" + id
                        + "','SIGN_IN',now()+interval '5 years')",
                "23514");
        assertThat(jdbc.sql("select id from iam.security_audit_log where id=?")
                        .param(id)
                        .query(UUID.class)
                        .list())
                .isEmpty();
        var insert =
                "insert into iam.security_audit_log(id,action,occurred_at,source_event_id) values(uuidv7(),'SIGN_IN',date_trunc('month',now()),'"
                        + id + "')";
        jdbc.sql(insert).update();
        fails(insert, "23505");
    }

    void denied(String sql) {
        fails(sql, "42501");
    }

    void fails(String sql, String state) {
        assertThatThrownBy(() -> jdbc.sql(sql).update())
                .rootCause()
                .isInstanceOfSatisfying(java.sql.SQLException.class, e -> assertThat(e.getSQLState())
                        .isEqualTo(state));
    }
}
