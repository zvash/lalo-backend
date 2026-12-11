package com.lalo;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.test.context.DynamicPropertyRegistrar;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.MountableFile;

@TestConfiguration(proxyBeanMethods = false)
public class PostgresTestConfiguration {

    @Bean
    PostgreSQLContainer postgres() {
        return new PostgreSQLContainer(TestImages.POSTGRES)
                .withDatabaseName("lalo")
                .withCopyFileToContainer(
                        MountableFile.forHostPath("dev/postgres/init/01-roles.sql"),
                        "/docker-entrypoint-initdb.d/01-roles.sql")
                .withReuse(true);
    }

    @Bean
    DynamicPropertyRegistrar postgresProperties(PostgreSQLContainer postgres) {
        return registry -> {
            registry.add("spring.datasource.url", postgres::getJdbcUrl);
            registry.add("spring.datasource.username", () -> "lalo_app");
            registry.add("spring.datasource.password", () -> "local-app");
            registry.add("spring.flyway.url", postgres::getJdbcUrl);
            registry.add("spring.flyway.user", () -> "lalo_owner");
            registry.add("spring.flyway.password", () -> "local-owner");
            registry.add("spring.flyway.default-schema", () -> "platform");
        };
    }
}
