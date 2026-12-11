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
class DatabaseSetupTests {

    @Autowired
    JdbcClient jdbc;

    // The security configuration needs a JwtDecoder; tests have no Keycloak.
    @MockitoBean
    JwtDecoder jwtDecoder;

    @Test
    void backendConnectsAsLaloAppWithoutBypassRls() {
        assertThat(jdbc.sql("select current_user").query(String.class).single()).isEqualTo("lalo_app");
        assertThat(jdbc.sql("select rolsuper or rolbypassrls from pg_roles where rolname = current_user")
                        .query(Boolean.class)
                        .single())
                .isFalse();
    }

    @Test
    void flywayCreatesTheSchemasAsLaloOwner() {
        var owners = jdbc.sql("""
                select r.rolname from pg_namespace n join pg_roles r on r.oid = n.nspowner
                where n.nspname in ('iam', 'org', 'chat', 'search', 'notify', 'modulith', 'platform')
                """).query(String.class).list();
        assertThat(owners).hasSize(7).containsOnly("lalo_owner");
    }
}
