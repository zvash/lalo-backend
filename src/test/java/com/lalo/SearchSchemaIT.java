package com.lalo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import fixture.db.OwnerJdbc;
import org.junit.jupiter.api.DisplayName;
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
class SearchSchemaIT {
    @MockitoBean
    JwtDecoder jwtDecoder;

    @Autowired
    JdbcClient jdbc;

    @Autowired
    PostgreSQLContainer db;

    @Test
    @DisplayName("TRD 7.2: one row per index, and the backend can only read and update them")
    void rowsAndRights() {
        assertThat(jdbc.sql("select index_name || ' ' || alias from search.index_state order by 1")
                        .query(String.class)
                        .list())
                .containsExactly("members lalo-members", "messages lalo-messages");
        assertThat(jdbc.sql("""
                select privilege from unnest(array['SELECT', 'INSERT', 'UPDATE', 'DELETE',
                    'TRUNCATE', 'REFERENCES', 'TRIGGER', 'MAINTAIN']) as privilege
                where has_table_privilege('lalo_app', 'search.index_state', privilege)
                """).query(String.class).list()).containsExactlyInAnyOrder("SELECT", "UPDATE");
        long first = next();
        assertThat(next()).isGreaterThan(first);
    }

    private long next() {
        return jdbc.sql("select nextval('search.document_version')")
                .query(Long.class)
                .single();
    }

    @ParameterizedTest
    @CsvSource(
            delimiter = '|',
            value = {
                "current_version=0 | index_state_current_version_check",
                "rebuild_status='DONE' | index_state_rebuild_status_check",
                "rebuild_status='IDLE', rebuild_cursor=uuidv7() | index_state_rebuild_cursor_check",
                "index_name='files' | index_state_index_name_check"
            })
    void invalidRows(String change, String constraint) {
        new OwnerJdbc(db).rollback(owner -> assertThatThrownBy(
                        () -> owner.sql("update search.index_state set " + change + " where index_name='members'")
                                .update())
                .hasMessageContaining(constraint));
    }
}
