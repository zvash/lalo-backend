package com.lalo.realtime;

import static fixture.realtime.RealtimeClient.ticket;
import static fixture.realtime.ValkeyProbe.ticketKey;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import fixture.realtime.RealtimeClient;
import fixture.web.ProbeWebTest;
import java.util.UUID;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.testcontainers.containers.GenericContainer;

@ProbeWebTest
class SubscriptionIT {
    @LocalServerPort
    int port;

    @Autowired
    StringRedisTemplate redis;

    @Autowired
    @Qualifier("valkey")
    GenericContainer<?> valkey;

    private final String token = "test-" + UUID.randomUUID();
    private String channel;

    private RealtimeClient open() {
        var value = ticket(port, token);
        var client = new RealtimeClient(port, value);
        client.ready();
        return client;
    }

    private void subscribers(int expected) {
        await().untilAsserted(() -> {
            var result = valkey.execInContainer("valkey-cli", "--raw", "PUBSUB", "NUMSUB", channel);
            assertThat(result.getStdout().trim()).isEqualTo(channel + "\n" + expected);
        });
    }

    @Test
    void sharesSubscriptionAndSerializesLastCloseWithNewOpen() throws Exception {
        channel = "rt:u:{" + redis.opsForValue().get(ticketKey(ticket(port, token))) + "}";
        try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
            var first = open();
            subscribers(1);
            var second = open();
            subscribers(1);
            var third = open();
            subscribers(1);
            var a = pool.submit(first::close);
            var b = pool.submit(second::close);
            var c = pool.submit(third::close);
            try (var next = open()) {
                a.get();
                b.get();
                c.get();
                subscribers(1);
            }
            subscribers(0);
            var one = pool.submit(this::open);
            var two = pool.submit(this::open);
            try (var x = one.get();
                    var y = two.get()) {
                subscribers(1);
            }
            subscribers(0);
        }
    }
}
