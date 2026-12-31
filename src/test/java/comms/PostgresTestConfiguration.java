package comms;

import java.util.Map;
import java.util.function.Supplier;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.test.context.DynamicPropertyRegistrar;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.MountableFile;

@TestConfiguration(proxyBeanMethods = false)
public class PostgresTestConfiguration {

    @Bean
    PostgreSQLContainer postgres() {
        // Do not reuse databases with the pre-workspace Flyway checksums (ADR-023).
        return container().withLabel("comms.test.schema", "workspace-v2").withReuse(true);
    }

    public static PostgreSQLContainer container() {
        return new PostgreSQLContainer(TestImages.POSTGRES)
                .withDatabaseName("comms")
                .withCopyFileToContainer(
                        MountableFile.forHostPath("dev/postgres/init/01-roles.sql"),
                        "/docker-entrypoint-initdb.d/01-roles.sql");
    }

    @Bean
    DynamicPropertyRegistrar postgresProperties(PostgreSQLContainer postgres) {
        return registry -> properties(postgres).forEach(registry::add);
    }

    public static Map<String, Supplier<Object>> properties(PostgreSQLContainer postgres) {
        return Map.of(
                "spring.datasource.url", postgres::getJdbcUrl,
                "spring.datasource.username", () -> "comms_app",
                "spring.datasource.password", () -> "local-app",
                "spring.flyway.url", postgres::getJdbcUrl,
                "spring.flyway.user", () -> "comms_owner",
                "spring.flyway.password", () -> "local-owner",
                "spring.flyway.default-schema", () -> "platform");
    }
}
