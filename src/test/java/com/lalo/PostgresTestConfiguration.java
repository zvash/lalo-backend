package com.lalo;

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
        return container().withReuse(true);
    }

    public static PostgreSQLContainer container() {
        return new PostgreSQLContainer(TestImages.POSTGRES)
                .withDatabaseName("lalo")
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
                "spring.datasource.username", () -> "lalo_app",
                "spring.datasource.password", () -> "local-app",
                "spring.flyway.url", postgres::getJdbcUrl,
                "spring.flyway.user", () -> "lalo_owner",
                "spring.flyway.password", () -> "local-owner",
                "spring.flyway.default-schema", () -> "platform");
    }
}
