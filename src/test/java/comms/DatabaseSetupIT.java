package comms;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@Import(PostgresTestConfiguration.class)
class DatabaseSetupIT {

    @Autowired
    JdbcClient jdbc;

    // The security configuration needs a JwtDecoder; tests have no Keycloak.
    @MockitoBean
    JwtDecoder jwtDecoder;

    @Test
    @Transactional
    void sqlErrorsDoNotContainRowValues() {
        jdbc.sql("create temporary table private_rows (email text unique) on commit drop")
                .update();
        var email = "private.row@example.test";
        var insert = jdbc.sql("insert into private_rows (email) values (?)").param(email);
        insert.update();
        assertThatThrownBy(insert::update)
                .isInstanceOf(DuplicateKeyException.class)
                .hasMessageNotContaining(email)
                .rootCause()
                .hasMessageContaining("private_rows_email_key")
                .hasMessageNotContaining(email);
    }

    @Test
    void backendConnectsAsCommsAppWithoutBypassRls() {
        assertThat(jdbc.sql("select current_user").query(String.class).single()).isEqualTo("comms_app");
        assertThat(jdbc.sql("select rolsuper or rolbypassrls from pg_roles where rolname = current_user")
                        .query(Boolean.class)
                        .single())
                .isFalse();
    }

    @Test
    void flywayCreatesTheSchemasAsCommsOwner() {
        var owners = jdbc.sql("""
                select r.rolname from pg_namespace n join pg_roles r on r.oid = n.nspowner
                where n.nspname in ('iam', 'org', 'chat', 'search', 'notify', 'modulith', 'platform')
                """).query(String.class).list();
        assertThat(owners).hasSize(7).containsOnly("comms_owner");
    }
}
