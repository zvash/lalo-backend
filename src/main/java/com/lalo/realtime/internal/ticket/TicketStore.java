package com.lalo.realtime.internal.ticket;

import static com.lalo.realtime.internal.RealtimeErrorCode.REALTIME_UNAVAILABLE;

import com.lalo.realtime.internal.RealtimeProperties;
import com.lalo.shared.ApiException;
import com.lalo.shared.UserId;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.dao.DataAccessException;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

@Component
@EnableConfigurationProperties(RealtimeProperties.class)
public final class TicketStore {
    private static final Duration RETRY_AFTER = Duration.ofSeconds(1);

    private final StringRedisTemplate redis;
    private final Duration ttl;
    private final Clock clock;
    private final Counter unavailable;
    private final io.micrometer.core.instrument.Clock monotonicClock;
    private volatile long retryAt = Long.MIN_VALUE;

    TicketStore(StringRedisTemplate redis, RealtimeProperties properties, Clock clock, MeterRegistry registry) {
        this.redis = redis;
        this.ttl = properties.ticketTtl();
        this.clock = clock;
        this.unavailable = registry.counter("lalo.realtime.unavailable");
        this.monotonicClock = registry.config().clock();
    }

    public Instant issue(UserId user, String ticket) {
        if (inBackoff()) {
            throw unavailableFailure();
        }
        var expiresAt = clock.instant().plus(ttl);
        try {
            if (Boolean.TRUE.equals(redis.opsForValue()
                    .setIfAbsent(Tickets.key(ticket), user.value().toString(), ttl))) {
                return expiresAt;
            }
        } catch (DataAccessException failure) {
            startBackoff();
        }
        throw unavailableFailure();
    }

    public Redemption redeem(@Nullable String ticket) {
        if (ticket == null || !Tickets.wellFormed(ticket)) {
            return new Missing();
        }
        if (inBackoff()) {
            return unavailableRedemption();
        }
        try {
            var user = redis.opsForValue().getAndDelete(Tickets.key(ticket));
            return user == null ? new Missing() : new Found(new UserId(UUID.fromString(user)));
        } catch (DataAccessException | IllegalArgumentException failure) {
            startBackoff();
            return unavailableRedemption();
        }
    }

    private boolean inBackoff() {
        return monotonicClock.monotonicTime() < retryAt;
    }

    private void startBackoff() {
        retryAt = monotonicClock.monotonicTime() + RETRY_AFTER.toNanos();
    }

    private ApiException unavailableFailure() {
        unavailable.increment();
        return ApiException.unavailable(REALTIME_UNAVAILABLE, RETRY_AFTER);
    }

    private Redemption unavailableRedemption() {
        unavailable.increment();
        return new Unavailable();
    }

    public sealed interface Redemption permits Found, Missing, Unavailable {}

    public record Found(UserId user) implements Redemption {}

    public record Missing() implements Redemption {}

    public record Unavailable() implements Redemption {}
}
