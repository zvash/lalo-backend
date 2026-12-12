package com.lalo.shared.internal.ratelimit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import fixture.web.UnknownPolicyController;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

class RateLimitStartupTests {
    private final ApplicationContextRunner context = new ApplicationContextRunner()
            .withInitializer(new ConfigDataApplicationContextInitializer())
            .withUserConfiguration(RateLimitConfiguration.class)
            .withBean(SimpleMeterRegistry.class, SimpleMeterRegistry::new)
            .withBean(LettuceConnectionFactory.class, () -> mock(LettuceConnectionFactory.class))
            .withBean(RequestMappingHandlerMapping.class);

    @Test
    void rejectsUnknownPoliciesBeforeServingRequests() {
        context.withBean(UnknownPolicyController.class).run(ctx -> {
            assertThat(ctx).hasFailed();
            assertThat(ctx.getStartupFailure()).hasMessageContaining("Unknown rate limit policy: unknown");
        });
    }

    @Test
    void rejectsInvalidLimitsEvenBeforeAHandlerUsesThem() {
        context.withPropertyValues(
                        "lalo.rate-limits.policies.search.limits[0].capacity=0",
                        "lalo.rate-limits.policies.search.limits[0].period=1m")
                .run(ctx -> assertThat(ctx).hasFailed());
    }
}
