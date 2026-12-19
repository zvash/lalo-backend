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
        local i, sent = 5, 0
        for f = 1, tonumber(ARGV[4]) do
          local payload, count = ARGV[i], tonumber(ARGV[i + 1])
          for c = i + 2, i + 1 + count do
            redis.call('PUBLISH', ARGV[c], payload)
            sent = sent + 1
          end
          i = i + 2 + count
        end
        return sent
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

    public record Frame(Envelope<?> event, List<UserId> recipients) {
        public Frame {
            recipients = List.copyOf(recipients);
        }

        private EventType type() {
            return Arrays.stream(EventType.values())
                    .filter(t -> t.wire().equals(event.type()))
                    .findFirst()
                    .orElseThrow();
        }
    }

    public void publish(Envelope<?> event, List<UserId> recipients, Gate gate) {
        publish(List.of(new Frame(event, recipients)), gate);
    }

    public void publish(List<Frame> frames, Gate gate) {
        if (!gate.keys.isEmpty() && (frames.size() != 1 || gate.keys.size() != 1))
            throw new IllegalArgumentException("A gate requires one frame and one key.");
        if (System.nanoTime() - retryAt < 0) throw unavailable();
        var args = new ArrayList<String>();
        args.add(Long.toString(gate.value));
        args.add(ttl);
        args.add(gate.store ? "1" : "0");
        args.add(Integer.toString(frames.size()));
        for (var frame : frames) {
            args.add(ChannelFrame.encode(json, frame.type(), frame.event));
            args.add(Integer.toString(frame.recipients.size()));
            frame.recipients.forEach(user -> args.add(UserChannels.name(user)));
        }
        long result;
        try {
            result = Objects.requireNonNull(redis.execute(PUBLISH, gate.keys, args.toArray()));
        } catch (RuntimeException failure) {
            retryAt = System.nanoTime() + TimeUnit.SECONDS.toNanos(1);
            throw unavailable();
        }
        if (result == -1) {
            meters.counter("lalo.realtime.dropped", "reason", "stale").increment();
            return;
        }
        for (var frame : frames) {
            if (publishTime != null && frame.type().message() && !frame.recipients.isEmpty())
                publishTime.record(java.time.Duration.between(frame.event.occurredAt(), java.time.Instant.now()));
            meters.summary("lalo.realtime.fanout.receivers", "type", frame.event.type())
                    .record(frame.recipients.size());
        }
    }

    private IllegalStateException unavailable() {
        meters.counter("lalo.realtime.unavailable").increment();
        return new IllegalStateException("Realtime publishing is unavailable.");
    }
}
