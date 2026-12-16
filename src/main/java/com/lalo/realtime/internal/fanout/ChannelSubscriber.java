package com.lalo.realtime.internal.fanout;

import com.lalo.shared.UserId;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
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

@Component
public final class ChannelSubscriber {
    private final RedisMessageListenerContainer container;

    ChannelSubscriber(@Qualifier("realtimeChannels") RedisMessageListenerContainer container) {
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

    public Runnable subscribe(UserId user) {
        var topic = new ChannelTopic(UserChannels.name(user));
        var listener = new Listener();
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

    private static final class Listener implements MessageListener, SubscriptionListener {
        private final CompletableFuture<Void> confirmed = new CompletableFuture<>();

        @Override
        public void onChannelSubscribed(byte[] channel, long count) {
            confirmed.complete(null);
        }

        @Override
        public void onMessage(Message message, byte[] pattern) {
            // PR 4 introduces the channel frame format. Never forward unvalidated bytes.
        }
    }
}
