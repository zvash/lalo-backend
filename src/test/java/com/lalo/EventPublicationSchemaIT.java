package com.lalo;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.charset.StandardCharsets;
import java.sql.DriverManager;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.core.io.ClassPathResource;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;
import org.springframework.jdbc.datasource.init.ScriptUtils;
import org.springframework.modulith.events.jdbc.JdbcRepositorySettings;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.testcontainers.postgresql.PostgreSQLContainer;

@SpringBootTest
@Import(PostgresTestConfiguration.class)
class EventPublicationSchemaIT {

    @MockitoBean
    JwtDecoder jwtDecoder;

    @Autowired
    PostgreSQLContainer postgres;

    @Autowired
    JdbcClient jdbc;

    @Test
    void jdbcVersionHasBeenReviewed() throws Exception {
        var reviewed = new ClassPathResource("modulith-events-jdbc-reviewed-version.txt")
                .getContentAsString(StandardCharsets.UTF_8)
                .trim();
        assertThat(JdbcRepositorySettings.class.getPackage().getImplementationVersion())
                .as("Review the JDBC schema before updating the reviewed version (TR-12)")
                .isNotBlank()
                .isEqualTo(reviewed);
    }

    @Test
    void flywayOwnsTheTable() {
        assertThat(jdbc.sql(
                                "select tableowner from pg_tables where schemaname = 'modulith' and tablename = 'event_publication'")
                        .query(String.class)
                        .single())
                .isEqualTo("lalo_owner");
    }

    @ParameterizedTest
    @CsvSource({
        "SELECT,true",
        "INSERT,true",
        "UPDATE,true",
        "DELETE,true",
        "TRUNCATE,false",
        "REFERENCES,false",
        "TRIGGER,false",
        "MAINTAIN,false"
    })
    void appHasOnlyRowPrivileges(String privilege, boolean allowed) {
        assertThat(jdbc.sql("select has_table_privilege('lalo_app', 'modulith.event_publication', ?)")
                        .param(privilege)
                        .query(Boolean.class)
                        .single())
                .isEqualTo(allowed);
    }

    @Test
    @DisplayName("TR-12: modulith.event_publication has the structure of the Spring Modulith 2.2 PostgreSQL schema")
    void matchesTheSpringModulithSchema() throws Exception {
        var scratch = "modulith_upstream_" + UUID.randomUUID().toString().replace("-", "");
        try (var connection = DriverManager.getConnection(postgres.getJdbcUrl(), "lalo_owner", "local-owner")) {
            var jdbc = JdbcClient.create(new SingleConnectionDataSource(connection, true));
            jdbc.sql("create schema " + scratch).update();
            try {
                jdbc.sql("set search_path to " + scratch).update();
                ScriptUtils.executeSqlScript(
                        connection,
                        new ClassPathResource(
                                "org/springframework/modulith/events/jdbc/schemas/v2/schema-postgresql.sql"));
                assertThat(columns(jdbc, "modulith")).isEqualTo(columns(jdbc, scratch));
                assertThat(primaryKey(jdbc, "modulith")).isEqualTo(primaryKey(jdbc, scratch));
                assertThat(indexes(jdbc, "modulith")).isEqualTo(indexes(jdbc, scratch));
            } finally {
                jdbc.sql("drop schema " + scratch + " cascade").update();
            }
        }
    }

    private static List<String> columns(JdbcClient jdbc, String schema) {
        return jdbc.sql("""
                    select column_name || ' ' || data_type || ' ' || is_nullable || ' ' || coalesce(column_default, '')
                    from information_schema.columns
                    where table_schema = ? and table_name = 'event_publication'
                    order by ordinal_position
                    """).param(schema).query(String.class).list();
    }

    private static String primaryKey(JdbcClient jdbc, String schema) {
        return jdbc.sql("""
                    select pg_get_constraintdef(oid) from pg_constraint
                    where conrelid = cast(? as regclass) and contype = 'p'
                    """)
                .param(schema + ".event_publication")
                .query(String.class)
                .single();
    }

    private static List<String> indexes(JdbcClient jdbc, String schema) {
        return jdbc.sql("""
                    select replace(indexdef, ' ON ' || schemaname || '.', ' ON ')
                    from pg_indexes
                    where schemaname = ? and tablename = 'event_publication'
                    order by indexname
                    """).param(schema).query(String.class).list();
    }
}
