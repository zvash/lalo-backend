package com.lalo.shared.internal.ratelimit;

import static java.nio.charset.StandardCharsets.UTF_8;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.lalo.shared.ApiException;
import com.lalo.shared.RateLimiter;
import io.github.bucket4j.Bucket;
import io.github.bucket4j.BucketConfiguration;
import io.github.bucket4j.ConsumptionProbe;
import io.github.bucket4j.TimeMeter;
import io.github.bucket4j.TimeoutException;
import io.github.bucket4j.distributed.ExpirationAfterWriteStrategy;
import io.github.bucket4j.distributed.proxy.ProxyManager;
import io.github.bucket4j.redis.lettuce.Bucket4jLettuce;
import io.lettuce.core.AbstractRedisClient;
import io.lettuce.core.RedisClient;
import io.lettuce.core.RedisException;
import io.lettuce.core.cluster.RedisClusterClient;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Duration;
import java.util.HashMap;
import java.util.Map;
import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;

class BucketRateLimiter implements RateLimiter {
    private static final Logger log = LoggerFactory.getLogger(BucketRateLimiter.class);
    private final RateLimitProperties settings;
    private final Map<String, BucketConfiguration> configurations = new HashMap<>();
    private final LettuceConnectionFactory connections;
    private final TimeMeter clock;
    private final Counter fallback;
    private final Cache<String, Bucket> local;
    private @Nullable AbstractRedisClient client;
    private @Nullable ProxyManager<byte[]> manager;
    private long retryAt = Long.MIN_VALUE;
    private long warnAt = Long.MIN_VALUE;

    BucketRateLimiter(
            RateLimitProperties settings, LettuceConnectionFactory connections, MeterRegistry meters, TimeMeter clock) {
        this.settings = settings;
        this.connections = connections;
        this.clock = clock;
        this.fallback = meters.counter("lalo.ratelimit.fallback");
        settings.policies().forEach((name, policy) -> configurations.put(name, policy.configuration()));
        local = Caffeine.newBuilder()
                .maximumSize(100_000)
                .expireAfterAccess(Duration.ofHours(1))
                .ticker(clock::currentTimeNanos)
                .build();
    }

    @Override
    public void consume(String policy, String subject, long cost) {
        if (!settings.enabled()) {
            return;
        }
        if (cost < 1 || subject.isBlank()) {
            throw new IllegalArgumentException("A subject and a positive cost are required.");
        }
        var configuration = configurations.get(policy);
        if (configuration == null) {
            throw new IllegalArgumentException("Unknown rate limit policy: " + policy);
        }
        var key = "lalo:rl:" + policy + ":" + subject;
        var probe = tryConsume(key, configuration, cost);
        if (!probe.isConsumed()) {
            long seconds = Math.ceilDiv(probe.getNanosToWaitForRefill(), 1_000_000_000L);
            throw ApiException.rateLimited(Duration.ofSeconds(Math.max(1, seconds)));
        }
    }

    private ConsumptionProbe tryConsume(String key, BucketConfiguration configuration, long cost) {
        var shared = sharedBuckets();
        if (shared != null) {
            try {
                return shared.builder()
                        .build(key.getBytes(UTF_8), () -> configuration)
                        .tryConsumeAndReturnRemaining(cost);
            } catch (RedisException | TimeoutException unavailable) {
                backOff();
            }
        }
        fallback.increment();
        return local.get(key, ignored -> localBucket(configuration)).tryConsumeAndReturnRemaining(cost);
    }

    private Bucket localBucket(BucketConfiguration configuration) {
        var builder = Bucket.builder().withCustomTimePrecision(clock);
        for (var limit : configuration.getBandwidths()) {
            builder.addLimit(limit);
        }
        return builder.build();
    }

    private synchronized @Nullable ProxyManager<byte[]> sharedBuckets() {
        if (clock.currentTimeNanos() < retryAt) {
            return null;
        }
        try {
            // Restarting the factory closes every connection owned by the previous client.
            var current = connections.getRequiredNativeClient();
            if (client != current) {
                manager = connect(current);
                client = current;
            }
            return manager;
        } catch (RedisException unavailable) {
            backOff();
            return null;
        }
    }

    // The builder opens a connection. Defer it until first use and let Spring's client own its lifecycle.
    private ProxyManager<byte[]> connect(AbstractRedisClient nativeClient) {
        var builder =
                switch (nativeClient) {
                    case RedisClient client -> Bucket4jLettuce.casBasedBuilder(client);
                    case RedisClusterClient cluster -> Bucket4jLettuce.casBasedBuilder(cluster);
                    default -> throw new IllegalStateException("Unsupported Valkey client.");
                };
        return builder.requestTimeout(connections.getClientConfiguration().getCommandTimeout())
                .expirationAfterWrite(
                        ExpirationAfterWriteStrategy.basedOnTimeForRefillingBucketUpToMax(Duration.ofSeconds(10)))
                .build();
    }

    private synchronized void backOff() {
        long now = clock.currentTimeNanos();
        retryAt = now + settings.fallbackRetry().toNanos();
        if (now >= warnAt) {
            warnAt = now + Duration.ofMinutes(1).toNanos();
            log.warn("Valkey is unavailable. Using local rate limits.");
        }
    }
}
