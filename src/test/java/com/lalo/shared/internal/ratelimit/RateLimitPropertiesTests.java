package com.lalo.shared.internal.ratelimit;

import static com.lalo.shared.internal.ratelimit.RateLimitProperties.Key.IP;
import static com.lalo.shared.internal.ratelimit.RateLimitProperties.Key.USER;
import static java.time.Duration.ofHours;
import static java.time.Duration.ofMinutes;
import static java.time.Duration.ofSeconds;
import static org.assertj.core.api.Assertions.assertThat;

import com.lalo.shared.internal.ratelimit.RateLimitProperties.Limit;
import com.lalo.shared.internal.ratelimit.RateLimitProperties.Policy;
import java.io.IOException;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.ConfigurationPropertySources;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.core.io.ClassPathResource;

class RateLimitPropertiesTests {
    static RateLimitProperties defaults() throws IOException {
        var sources = new YamlPropertySourceLoader().load("main", new ClassPathResource("application.yaml"));
        return new Binder(ConfigurationPropertySources.from(sources))
                .bind("lalo.rate-limits", RateLimitProperties.class)
                .get();
    }

    @Test
    void bindsAllEightBackendPoliciesFromTheMainConfiguration() throws IOException {
        var settings = defaults();
        assertThat(settings.enabled()).isTrue();
        assertThat(settings.fallbackRetry()).isEqualTo(ofSeconds(5));
        assertThat(settings.policies())
                .containsExactlyInAnyOrderEntriesOf(Map.of(
                        "message-send",
                        new Policy(USER, List.of(new Limit(10, ofSeconds(1)), new Limit(300, ofMinutes(1)))),
                        "member-names",
                        new Policy(USER, List.of(new Limit(20, ofHours(1)))),
                        "org-create",
                        new Policy(USER, List.of(new Limit(10, ofHours(1)))),
                        "group-create",
                        new Policy(USER, List.of(new Limit(20, ofHours(1)))),
                        "group-add",
                        new Policy(USER, List.of(new Limit(200, ofHours(1)))),
                        "search",
                        new Policy(USER, List.of(new Limit(30, ofMinutes(1)))),
                        "realtime-ticket",
                        new Policy(USER, List.of(new Limit(10, ofMinutes(1)))),
                        "invitation-preview",
                        new Policy(IP, List.of(new Limit(30, ofMinutes(1))))));
    }
}
