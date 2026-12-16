package com.lalo.realtime.internal.fanout;

import com.lalo.realtime.internal.RealtimeProperties;
import com.lalo.realtime.internal.envelope.Envelope;
import com.lalo.realtime.internal.envelope.EventType;
import com.lalo.shared.*;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.*;
import java.util.concurrent.TimeUnit;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

@Component
public final class FanoutPublisher {
    // Decimal length and lexical order preserve adjacent long values beyond Lua's exact integer range.
    private static final DefaultRedisScript<Long> PUBLISH = new DefaultRedisScript<>("""
        if #KEYS == 1 then
          local current = redis.call('GET', KEYS[1])
          local value = ARGV[1]
          if current and (#value < #current or (#value == #current and value <= current)) then return -1 end
          if ARGV[3] == '1' then redis.call('SET', KEYS[1], value, 'PX', ARGV[2]) end
        end
        for i = 5, #ARGV do redis.call('PUBLISH', ARGV[i], ARGV[4]) end
        return #ARGV - 4
        """, Long.class);

    private final StringRedisTemplate redis;
    private final ObjectMapper json;
    private final MeterRegistry meters;
    private final String ttl;
    private final io.micrometer.core.instrument.Timer publishTime;
    private volatile long retryAt = System.nanoTime();

    FanoutPublisher(
            StringRedisTemplate redis,
            ObjectMapper json,
            MeterRegistry meters,
            RealtimeProperties properties,
            org.springframework.core.env.Environment env) {
        publishTime = env.matchesProfiles("local") && env.getProperty("lalo.load.timings", Boolean.class, false)
                ? meters.timer("lalo.load.message.publish")
                : null;
        this.redis = redis;
        this.json = json;
        this.meters = meters;
        ttl = Long.toString(properties.gateTtl().toMillis());
    }

    public record Gate(List<String> keys, long value, boolean store) {
        public static Gate message(UUID id, int version, boolean store) {
            return new Gate(List.of("rt:mv:{" + id + "}"), version, store);
        }

        public static Gate read(UserId user, ConversationId conversation, long position) {
            return new Gate(List.of("rt:rd:{" + user.value() + "}:{" + conversation.value() + "}"), position, true);
        }

        public static Gate none() {
            return new Gate(List.of(), 0, false);
        }
    }

    public void control(UserId user, MembershipFrame control) {
        if (System.nanoTime() - retryAt < 0) throw unavailable();
        try {
            redis.convertAndSend(UserChannels.name(user), "membership:1\n" + json.writeValueAsString(control));
        } catch (RuntimeException failure) {
            retryAt = System.nanoTime() + TimeUnit.SECONDS.toNanos(1);
            throw unavailable();
        }
    }

    public void publish(Envelope<?> event, List<UserId> recipients, Gate gate) {
        if (System.nanoTime() - retryAt < 0) throw unavailable();
        var type = Arrays.stream(EventType.values())
                .filter(t -> t.wire().equals(event.type()))
                .findFirst()
                .orElseThrow();
        var args = new ArrayList<String>(4 + recipients.size());
        args.add(Long.toString(gate.value));
        args.add(ttl);
        args.add(gate.store ? "1" : "0");
        args.add(ChannelFrame.encode(json, type, event));
        recipients.forEach(user -> args.add(UserChannels.name(user)));
        long result;
        try {
            result = Objects.requireNonNull(redis.execute(PUBLISH, gate.keys, args.toArray()));
        } catch (RuntimeException failure) {
            retryAt = System.nanoTime() + TimeUnit.SECONDS.toNanos(1);
            throw unavailable();
        }
        if (publishTime != null && type.message() && result > 0)
            publishTime.record(java.time.Duration.between(event.occurredAt(), java.time.Instant.now()));
        if (result == -1)
            meters.counter("lalo.realtime.dropped", "reason", "stale").increment();
        else
            meters.summary("lalo.realtime.fanout.receivers", "type", type.wire())
                    .record(result);
    }

    private IllegalStateException unavailable() {
        meters.counter("lalo.realtime.unavailable").increment();
        return new IllegalStateException("Realtime publishing is unavailable.");
    }
}
