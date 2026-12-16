package com.lalo.realtime.internal.fanout;

import com.lalo.shared.UserId;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.context.annotation.Bean;
import org.springframework.core.task.SyncTaskExecutor;
import org.springframework.data.redis.connection.Message;
import org.springframework.data.redis.connection.MessageListener;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.connection.SubscriptionListener;
import org.springframework.data.redis.listener.ChannelTopic;
import org.springframework.data.redis.listener.RedisMessageListenerContainer;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

@Component
public final class ChannelSubscriber {
    private final RedisMessageListenerContainer container;

    private final ObjectMapper json;
    private final Counter malformed;

    ChannelSubscriber(
            @Qualifier("realtimeChannels") RedisMessageListenerContainer container,
            ObjectMapper json,
            MeterRegistry meters) {
        this.json = json;
        malformed = meters.counter("lalo.realtime.dropped", "reason", "malformed");
        this.container = container;
    }

    @Bean
    static RedisMessageListenerContainer realtimeChannels(RedisConnectionFactory factory) {
        var container = new RedisMessageListenerContainer();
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
