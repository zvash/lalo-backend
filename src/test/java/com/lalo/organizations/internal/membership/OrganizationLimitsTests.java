package com.lalo.organizations.internal.membership;

import static org.assertj.core.api.Assertions.*;

import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

class OrganizationLimitsTests {
    @EnableConfigurationProperties(OrganizationLimits.class)
    static class Config {}

    final ApplicationContextRunner context = new ApplicationContextRunner().withUserConfiguration(Config.class);

    @Test
    void defaultLimit() {
        context.run(c ->
                assertThat(c.getBean(OrganizationLimits.class).maxMembers()).isEqualTo(10000));
    }

    @Test
    void requiresPositiveLimit() {
        context.withPropertyValues("lalo.organizations.max-members=0").run(c -> {
            assertThat(c).hasFailed();
            assertThat(c.getStartupFailure())
                    .hasRootCauseInstanceOf(
                            org.springframework.boot.context.properties.bind.validation.BindValidationException.class);
        });
    }
}
