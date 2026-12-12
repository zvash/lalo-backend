package com.lalo.shared.internal.idempotency;

import com.lalo.shared.internal.idempotency.Reservation.Done;
import com.lalo.shared.internal.idempotency.Reservation.Reserved;
import com.lalo.shared.internal.idempotency.Reservation.Running;
import com.lalo.shared.internal.idempotency.Reservation.Unavailable;
import io.micrometer.core.instrument.Clock;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import tools.jackson.databind.ObjectMapper;

final class IdempotencyStore {
    private static final Logger log = LoggerFactory.getLogger(IdempotencyStore.class);
    private static final RedisScript<Long> FINISH = RedisScript.of("""
            if redis.call('GET', KEYS[1]) ~= ARGV[1] then return 0 end
            if ARGV[2] == '' then return redis.call('DEL', KEYS[1]) end
            redis.call('SET', KEYS[1], ARGV[2], 'PX', ARGV[3])
            return 1
            """, Long.class);

    @ConfigurationProperties("lalo.idempotency")
    record Settings(Duration ttl, Duration lockTimeout) {
        Settings {
            if (ttl.toMillis() < 1 || lockTimeout.toMillis() < 1) {
                throw new IllegalArgumentException("Idempotency timeouts must be at least one millisecond.");
            }
        }
    }

    private final StringRedisTemplate redis;
    private final ObjectMapper mapper;
    private final Settings settings;
    private final Counter unavailable;
    private final Clock clock;
    private final AtomicLong nextWarning = new AtomicLong(Long.MIN_VALUE);
    private volatile long retryAt = Long.MIN_VALUE;

    IdempotencyStore(StringRedisTemplate redis, ObjectMapper mapper, Settings settings, MeterRegistry registry) {
        this.redis = redis;
        this.mapper = mapper;
        this.settings = settings;
        this.unavailable = registry.counter("lalo.idempotency.unavailable");
        this.clock = registry.config().clock();
    }

    Reservation reserve(String key, String fingerprint) {
        if (clock.monotonicTime() < retryAt) {
            unavailable.increment();
            return new Unavailable();
        }
        var reserved = new Reserved(key, fingerprint, UUID.randomUUID());
        try {
            // SET NX GET returns the previous value in the same command that tries to acquire the lease.
            var previous = redis.opsForValue()
                    .setGet(key, reserved.lease(), spec -> spec.ifAbsent().expire(settings.lockTimeout()));
            if (previous == null) {
                return reserved;
            }
            return previous.startsWith("{")
                    ? mapper.readValue(previous, Done.class)
                    : new Running(previous.substring(0, previous.indexOf(':')));
        } catch (DataAccessException failure) {
            recordFailure();
            return new Unavailable();
        }
    }

    /** A null result releases the lease. A stale worker cannot change a newer lease or completed response. */
    void finish(Reserved reservation, @Nullable Done result) {
        try {
            redis.execute(
                    FINISH,
                    List.of(reservation.key()),
                    reservation.lease(),
                    result == null ? "" : mapper.writeValueAsString(result),
                    Long.toString(settings.ttl().toMillis()));
        } catch (DataAccessException failure) {
            recordFailure();
        }
    }

    private void recordFailure() {
        unavailable.increment();
        long now = clock.monotonicTime();
        retryAt = now + Duration.ofSeconds(1).toNanos();
        long next = nextWarning.get();
        if (now >= next
                && nextWarning.compareAndSet(next, now + Duration.ofMinutes(1).toNanos())) {
            log.warn("Valkey is unavailable. Skipping idempotency checks.");
        }
    }
}
