package com.lalo;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.testcontainers.postgresql.PostgreSQLContainer;

/** A reimported Keycloak realm assigns new subjects to the same seeded email addresses. */
@TestConfiguration(proxyBeanMethods = false)
public class IsolatedPostgresTestConfiguration extends PostgresTestConfiguration {
    @Bean
    @Override
    PostgreSQLContainer postgres() {
        return container();
    }
}
