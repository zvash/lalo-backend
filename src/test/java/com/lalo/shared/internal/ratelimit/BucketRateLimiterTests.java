package com.lalo.shared.internal.ratelimit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.mockito.Mockito.*;

import com.lalo.shared.ApiException;
import com.lalo.shared.CommonErrorCode;
import com.lalo.shared.internal.ratelimit.RateLimitProperties.Key;
import com.lalo.shared.internal.ratelimit.RateLimitProperties.Limit;
import com.lalo.shared.internal.ratelimit.RateLimitProperties.Policy;
import io.github.bucket4j.TimeMeter;
import io.lettuce.core.RedisConnectionException;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.io.IOException;
import java.time.Duration;
import java.util.HashMap;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;

@ExtendWith(OutputCaptureExtension.class)
class BucketRateLimiterTests {
    private final SimpleMeterRegistry meters = new SimpleMeterRegistry();
    private final LettuceConnectionFactory connections = mock(LettuceConnectionFactory.class);
    private long now;
    private BucketRateLimiter limiter;

    @BeforeEach
    void offline() throws IOException {
        var policies = new HashMap<>(RateLimitPropertiesTests.defaults().policies());
        policies.put("probe", new Policy(Key.USER, List.of(new Limit(3, Duration.ofMinutes(1)))));
        var settings = new RateLimitProperties(true, Duration.ofSeconds(5), policies);
        when(connections.getRequiredNativeClient())
                .thenThrow(new RedisConnectionException("private connection details"));
        limiter = new BucketRateLimiter(settings, connections, meters, new TimeMeter() {
            @Override
            public long currentTimeNanos() {
                return now;
            }

            @Override
            public boolean isWallClockBased() {
                return false;
            }
        });
    }

    @Test
    void refillsAllThreeTokensAtTheBoundaryAndRoundsWaitUp() {
        for (int i = 0; i < 3; i++) {
            limiter.consume("probe", "user", 1);
        }
        denied("probe", 1, 60);
        now = Duration.ofMillis(20_001).toNanos();
        denied("probe", 1, 40);
        now = Duration.ofMinutes(1).toNanos() - 1;
        denied("probe", 1, 1);
        now++;
        limiter.consume("probe", "user", 3);
    }

    @Test
    @DisplayName("CHT-13: both send limits apply to the same user and refill independently")
    void checksBothSendWindows() {
        for (int second = 0; second < 30; second++) {
            now = Duration.ofSeconds(second).toNanos();
            for (int send = 0; send < 10; send++) {
                limiter.consume("message-send", "user", 1);
            }
            now += Duration.ofMillis(100).toNanos();
            denied("message-send", 1, second == 29 ? 31 : 1);
        }
        now = Duration.ofSeconds(30).toNanos();
        denied("message-send", 1, 30);
        limiter.consume("message-send", "someone else", 1);
        now = Duration.ofMinutes(1).toNanos();
        limiter.consume("message-send", "user", 10);
    }

    @Test
    @DisplayName("GRP-17: reject the whole batch without taking tokens and count group creation separately")
    void chargesPeopleAndGroupsSeparately() {
        limiter.consume("group-add", "user", 150);
        denied("group-add", 60, 3600);
        limiter.consume("group-add", "user", 50);
        denied("group-add", 1, 3600);
        limiter.consume("group-create", "user", 20);
        denied("group-create", 1, 3600);
    }

    @Test
    void countsEveryFallbackBacksOffAndThrottlesSafeWarnings(CapturedOutput output) {
        for (int second = 0; second <= 60; second++) {
            now = Duration.ofSeconds(second).toNanos();
            limiter.consume("group-add", "private subject", 1);
        }
        verify(connections, times(13)).getRequiredNativeClient();
        assertThat(meters.get("lalo.ratelimit.fallback").counter().count()).isEqualTo(61);
        assertThat(output.getAll()).doesNotContain("private connection details", "private subject");
        assertThat(output.getAll().lines().filter(line -> line.contains("Using local rate limits")))
                .hasSize(2);
    }

    private void denied(String policy, long cost, long seconds) {
        var error = catchThrowableOfType(ApiException.class, () -> limiter.consume(policy, "user", cost));
        assertThat(error.errorCode()).isEqualTo(CommonErrorCode.RATE_LIMITED);
        assertThat(error.retryAfter()).isEqualTo(Duration.ofSeconds(seconds));
    }
}
