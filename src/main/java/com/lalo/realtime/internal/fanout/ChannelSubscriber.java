package com.lalo.realtime.internal.fanout;

import com.lalo.shared.UserId;
import io.lettuce.core.*;
import io.lettuce.core.pubsub.StatefulRedisPubSubConnection;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Bean;
import org.springframework.core.task.SyncTaskExecutor;
import org.springframework.data.redis.connection.Message;
import org.springframework.data.redis.connection.MessageListener;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.connection.SubscriptionListener;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.listener.ChannelTopic;
import org.springframework.data.redis.listener.RedisMessageListenerContainer;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

@Component
public final class ChannelSubscriber {
    private final RedisMessageListenerContainer container;

    private final StringRedisTemplate redis;
    private final ChannelTopic topic = new ChannelTopic("rt:i:{" + UUID.randomUUID() + "}");
    private volatile Runnable gap = () -> {};
    private volatile boolean broken;
    private volatile boolean listening;
    private volatile boolean stopped;
    private final AtomicInteger missed = new AtomicInteger();
    private volatile CompletableFuture<Void> reply = new CompletableFuture<>();
    private volatile String nonce = "";
    private final MessageListener echo = (message, pattern) -> {
        if (nonce.equals(new String(message.getBody(), java.nio.charset.StandardCharsets.UTF_8))) {
            missed.set(0);
            reply.complete(null);
        }
    };

    public void onGap(Runnable callback) {
        gap = callback;
    }

    private void lost() {
        if (stopped || broken) return;
        broken = true;
        gap.run();
    }

    public boolean available() {
        return !stopped && !broken;
    }

    public synchronized boolean healthy() {
        if (stopped) return false;
        if (!broken && listening) return true;
        try {
            if (!listening) {
                container.addMessageListener(echo, topic);
                listening = true;
            }
            publishProbe();
            reply.orTimeout(2, TimeUnit.SECONDS).join();
            broken = false;
            return true;
        } catch (RuntimeException failure) {
            lost();
            return false;
        }
    }

    private void publishProbe() {
        reply = new CompletableFuture<>();
        nonce = UUID.randomUUID().toString();
        redis.convertAndSend(topic.getTopic(), nonce);
    }

    public synchronized void probe() {
        if (!listening || stopped || broken) return;
        if (missed.get() >= 2) {
            lost();
            return;
        }
        try {
            missed.incrementAndGet();
            publishProbe();
        } catch (RuntimeException failure) {
            lost();
        }
    }

    // Spring can restart a paused context. The old subscription no longer proves readiness.
    public synchronized void resume() {
        if (!stopped) return;
        if (!container.isRunning()) container.start();
        broken = listening;
        missed.set(0);
        stopped = false;
    }

    public void stop() {
        stopped = true;
        container.stop();
    }

    private final ObjectMapper json;
    private final Counter malformed;

    ChannelSubscriber(
            @Qualifier("realtimeChannels") RedisMessageListenerContainer container,
            StringRedisTemplate redis,
            LettuceConnectionFactory factory,
            ObjectMapper json,
            MeterRegistry meters) {
        this.json = json;
        this.redis = redis;
        factory.getNativeClient().addListener(new RedisConnectionStateListener() {
            @Override
            public void onRedisDisconnected(RedisChannelHandler<?, ?> connection) {
                if (connection instanceof StatefulRedisPubSubConnection<?, ?> && listening) lost();
            }
        });

        malformed = meters.counter("lalo.realtime.dropped", "reason", "malformed");
        this.container = container;
    }

    @Bean
    static RedisMessageListenerContainer realtimeChannels(RedisConnectionFactory factory) {
        var container = new RedisMessageListenerContainer();
        container.setPhase(Integer.MAX_VALUE - 768);
        container.setConnectionFactory(factory);
        container.setTaskExecutor(new SyncTaskExecutor());
        container.setSubscriptionExecutor(Thread::startVirtualThread);
        return container;
    }

    public Runnable subscribe(UserId user, Consumer<ChannelFrame> deliver, Consumer<MembershipFrame> control) {
        var topic = new ChannelTopic(UserChannels.name(user));
        var listener = new Listener(deliver, control);
        Runnable remove = () -> container.removeMessageListener(listener, topic);
        try {
            container.addMessageListener(listener, topic);
            listener.confirmed.orTimeout(2, TimeUnit.SECONDS).join();
            return remove;
        } catch (RuntimeException failure) {
            remove.run();
            throw failure;
        }
    }

    private final class Listener implements MessageListener, SubscriptionListener {
        private final Consumer<MembershipFrame> control;
        private final Consumer<ChannelFrame> deliver;

        Listener(Consumer<ChannelFrame> deliver, Consumer<MembershipFrame> control) {
            this.deliver = deliver;
            this.control = control;
        }

        private final CompletableFuture<Void> confirmed = new CompletableFuture<>();

        @Override
        public void onChannelSubscribed(byte[] channel, long count) {
            confirmed.complete(null);
        }

        @Override
        public void onMessage(Message message, byte[] pattern) {
            ChannelFrame frame;
            try {
                if (message.getBody()[0] == 'm') {
                    String raw = new String(message.getBody(), java.nio.charset.StandardCharsets.UTF_8);
                    if (!raw.startsWith("membership:1\n")) throw new IllegalArgumentException();
                    control.accept(json.readValue(raw.substring(13), MembershipFrame.class));
                    return;
                }
                frame = ChannelFrame.decode(json, message.getBody());
            } catch (RuntimeException invalid) {
                malformed.increment();
                return;
            }
            deliver.accept(frame);
        }
    }
}
