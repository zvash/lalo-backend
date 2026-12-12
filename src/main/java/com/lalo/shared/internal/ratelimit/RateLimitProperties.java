package com.lalo.shared.internal.ratelimit;

import io.github.bucket4j.Bandwidth;
import io.github.bucket4j.BucketConfiguration;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

@ConfigurationProperties("lalo.rate-limits")
record RateLimitProperties(
        @DefaultValue("true") boolean enabled, Duration fallbackRetry, Map<String, Policy> policies) {
    RateLimitProperties {
        if (!fallbackRetry.isPositive()) {
            throw new IllegalArgumentException("The rate limit retry delay must be positive.");
        }
        policies = Map.copyOf(policies);
    }

    enum Key {
        USER,
        IP,
        ORG
    }

    record Policy(Key key, List<Limit> limits) {
        Policy {
            Objects.requireNonNull(key, "A rate limit key is required.");
            limits = List.copyOf(limits);
        }

        BucketConfiguration configuration() {
            return new BucketConfiguration(limits.stream()
                    .map(limit -> Bandwidth.builder()
                            .capacity(limit.capacity())
                            .refillIntervally(limit.capacity(), limit.period())
                            .build())
                    .toList());
        }
    }

    record Limit(long capacity, Duration period) {}

    Policy requirePolicy(String name) {
        var policy = policies.get(name);
        if (policy == null) {
            throw new IllegalArgumentException("Unknown rate limit policy: " + name);
        }
        return policy;
    }
}
