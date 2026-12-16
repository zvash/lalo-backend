package com.lalo.realtime;

import static fixture.realtime.RealtimeClient.ticket;
import static fixture.realtime.ValkeyProbe.ticketKey;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

import com.lalo.organizations.MemberDirectory;
import com.lalo.realtime.internal.socket.SessionRegistry;
import com.lalo.shared.UserId;
import fixture.realtime.RawWebSocket;
import fixture.realtime.RealtimeClient;
import fixture.web.ProbeWebTest;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

@ProbeWebTest
@TestPropertySource(
        properties = {
            "lalo.rate-limits.policies.realtime-ticket.key=user",
            "lalo.rate-limits.policies.realtime-ticket.limits[0].capacity=30",
            "lalo.rate-limits.policies.realtime-ticket.limits[0].period=1m"
        })
class SessionLimitIT {
    @Autowired
    StringRedisTemplate redis;

    @LocalServerPort
    int port;

    @MockitoBean
    MemberDirectory directory;

    private final String token = "test-" + UUID.randomUUID();
    private String key;

    @BeforeEach
    void setup() {
        var user = redis.opsForValue().get(ticketKey(ticket(port, token)));
        key = "rt:s:{" + user + "}";
    }

    private RealtimeClient open() {
        return new RealtimeClient(port, ticket(port, token));
    }

    @Test
    void refusesNewestUntilOneCloses() {
        var clients = new ArrayList<RealtimeClient>();
        try {
            for (int i = 0; i < 10; i++) {
                var socket = open();
                clients.add(socket);
                socket.ready();
            }
            try (var extra = open()) {
                assertThat(extra.closeCode()).isEqualTo(4003);
                assertThat(extra.reason).isEqualTo("TOO_MANY_SESSIONS");
                assertThat(extra.receivedFrame()).isFalse();
            }
            assertThat(redis.opsForZSet().size(key)).isEqualTo(10);
            try (var other = new RealtimeClient(port, ticket(port, "test-" + UUID.randomUUID()))) {
                other.ready();
            }
            clients.removeFirst().close();
            await().until(() -> redis.opsForZSet().size(key) == 9);
            try (var next = open()) {
                next.ready();
            }
        } finally {
            clients.forEach(RealtimeClient::close);
        }
    }

    @Test
    void crashedSlotsExpire() {
        for (int i = 0; i < 10; i++) redis.opsForZSet().add(key, "gone-" + i, System.currentTimeMillis() + 1000);
        redis.expire(key, Duration.ofSeconds(1));
        try (var extra = open()) {
            assertThat(extra.closeCode()).isEqualTo(4003);
        }
        await().until(() -> !redis.hasKey(key));
        try (var next = open()) {
            next.ready();
        }
    }

    @Test
    void renewsOnlyExistingSlots(@Autowired SessionRegistry registry) {
        try (var client = open()) {
            client.ready();
            var id = redis.opsForZSet().range(key, 0, 0).iterator().next();
            redis.opsForZSet().add(key, id, System.currentTimeMillis() + 5000);
            registry.renewSlots();
            assertThat(redis.opsForZSet().score(key, id)).isGreaterThan((double) System.currentTimeMillis() + 30000);
            redis.delete(key);
            registry.renewSlots();
            assertThat(client.closeCode()).isEqualTo(1013);
            assertThat(redis.hasKey(key)).isFalse();
        }
    }

    @Test
    void dependencyFailureConsumesTicketAndFailedSetupOnlyReleasesItsClaim() throws Exception {
        try (var existing = open()) {
            existing.ready();
            var original = redis.opsForZSet().range(key, 0, -1);
            when(directory.activeOrganizations(any(UserId.class)))
                    .thenReturn(Set.of())
                    .thenThrow(new IllegalStateException("dependency"));
            try (var failed = open()) {
                assertThat(failed.closeCode()).isEqualTo(1013);
                assertThat(failed.receivedFrame()).isFalse();
            }
            assertThat(redis.opsForZSet().range(key, 0, -1)).isEqualTo(original);
            var lost = ticket(port, token);
            assertThat(RawWebSocket.upgrade(port, "?ticket=" + lost, "")).isEqualTo(503);
            assertThat(redis.hasKey(ticketKey(lost))).isFalse();
            assertThat(existing.closed.isDone()).isFalse();
        }
    }
}
