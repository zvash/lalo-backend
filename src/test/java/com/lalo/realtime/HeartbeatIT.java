package com.lalo.realtime;

import static org.assertj.core.api.Assertions.assertThat;

import fixture.realtime.*;
import fixture.web.ProbeWebTest;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.test.context.TestPropertySource;

@ProbeWebTest
@TestPropertySource(properties = "lalo.realtime.ping-interval=200ms")
class HeartbeatIT {
    @LocalServerPort
    int port;

    @Test
    void pongAndTimeout(@Autowired StringRedisTemplate redis) throws Exception {
        String token = "test-" + java.util.UUID.randomUUID();
        try (var socket = new RealtimeClient(port, RealtimeClient.ticket(port, token))) {
            socket.ready(200);
            var ticket = RealtimeClient.ticket(port, token);
            var key = "rt:s:{" + redis.opsForValue().get(ValkeyProbe.ticketKey(ticket)) + "}";
            assertThat(RawWebSocket.ignorePings(port, ticket)).isEqualTo(4004);
            socket.quiet();
            assertThat(socket.closed).isNotDone();
            assertThat(redis.opsForZSet().size(key)).isEqualTo(1);
        }
    }
}
