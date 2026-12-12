package com.lalo.shared.internal.idempotency;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import io.micrometer.core.instrument.MockClock;
import io.micrometer.core.instrument.simple.SimpleConfig;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.data.redis.core.StringRedisTemplate;
import tools.jackson.databind.json.JsonMapper;

@ExtendWith(OutputCaptureExtension.class)
class IdempotencyStoreTests {
    @Test
    void countsEveryMissButBacksOffAndWarnsOnlyOncePerMinute(CapturedOutput output) {
        var clock = new MockClock();
        var redis = mock(StringRedisTemplate.class);
        when(redis.opsForValue()).thenThrow(new QueryTimeoutException("private exception"));
        var meters = new SimpleMeterRegistry(SimpleConfig.DEFAULT, clock);
        try {
            var settings = new IdempotencyStore.Settings(Duration.ofHours(24), Duration.ofSeconds(60));
            var store = new IdempotencyStore(redis, new JsonMapper(), settings, meters);
            for (int second = 0; second <= 60; second++) {
                for (int attempt = 0; attempt < 2; attempt++) {
                    assertThat(store.reserve("private key", "private fingerprint"))
                            .isInstanceOf(Reservation.Unavailable.class);
                }
                clock.add(Duration.ofSeconds(1));
            }
            verify(redis, times(61)).opsForValue();
            assertThat(meters.get("lalo.idempotency.unavailable").counter().count())
                    .isEqualTo(122);
            assertThat(output.getAll()).doesNotContain("private key", "private fingerprint", "private exception");
            assertThat(output.getAll().lines().filter(line -> line.contains("Valkey is unavailable")))
                    .hasSize(2);
        } finally {
            meters.close();
        }
    }
}
