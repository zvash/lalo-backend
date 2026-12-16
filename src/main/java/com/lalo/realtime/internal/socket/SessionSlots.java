package com.lalo.realtime.internal.socket;

import static java.nio.charset.StandardCharsets.UTF_8;

import com.lalo.realtime.internal.RealtimeProperties;
import com.lalo.shared.UserId;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.List;
import org.springframework.data.redis.connection.ReturnType;
import org.springframework.data.redis.core.RedisCallback;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Component;

@Component
final class SessionSlots {
    private static final DefaultRedisScript<Long> SLOT = new DefaultRedisScript<>("""
        local t = redis.call('TIME')
        local now = t[1] * 1000 + math.floor(t[2] / 1000)
        redis.call('ZREMRANGEBYSCORE', KEYS[1], '-inf', now)
        local live = redis.call('ZSCORE', KEYS[1], ARGV[1])
        if ARGV[4] == 'renew' and not live then return -1 end
        if not live and redis.call('ZCARD', KEYS[1]) >= tonumber(ARGV[2]) then return 0 end
        redis.call('ZADD', KEYS[1], now + tonumber(ARGV[3]), ARGV[1])
        redis.call('PEXPIRE', KEYS[1], tonumber(ARGV[3]))
        return 1
        """, Long.class);
    private final StringRedisTemplate redis;
    private final String maximum;
    private final String ttl;
    private final Counter unavailable;

    SessionSlots(StringRedisTemplate redis, RealtimeProperties settings, MeterRegistry meters) {
        this.redis = redis;
        maximum = Integer.toString(settings.maxSessionsPerUser());
        ttl = Long.toString(settings.sessionSlotTtl().toMillis());
        unavailable = meters.counter("lalo.realtime.unavailable");
    }

    private static String key(UserId user) {
        return "rt:s:{" + user.value() + "}";
    }

    boolean claim(RealtimeSession session) {
        var result = redis.execute(SLOT, List.of(key(session.user)), session.id, maximum, ttl, "claim");
        if (result == null) throw new IllegalStateException("Unconfirmed slot");
        return result == 1;
    }

    List<Object> renew(List<RealtimeSession> sessions) {
        byte[] script = SLOT.getScriptAsString().getBytes(UTF_8);
        return redis.executePipelined((RedisCallback<Object>) connection -> {
            for (var session : sessions) {
                connection
                        .scriptingCommands()
                        .eval(
                                script,
                                ReturnType.INTEGER,
                                1,
                                key(session.user).getBytes(UTF_8),
                                session.id.getBytes(UTF_8),
                                maximum.getBytes(UTF_8),
                                ttl.getBytes(UTF_8),
                                "renew".getBytes(UTF_8));
            }
            return null;
        });
    }

    void release(RealtimeSession session) {
        try {
            redis.opsForZSet().remove(key(session.user), session.id);
        } catch (RuntimeException ignored) {
            unavailable.increment(); // The lease still expires.
        }
    }
}
