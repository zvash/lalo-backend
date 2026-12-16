package com.lalo.realtime;

import static fixture.realtime.RawWebSocket.upgrade;
import static fixture.realtime.ValkeyProbe.ticketKey;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.lalo.PostgresTestConfiguration;
import com.lalo.ValkeyTestConfiguration;
import fixture.db.OwnerJdbc;
import fixture.realtime.RealtimeClient;
import fixture.security.TestIssuer;
import fixture.security.TestIssuerConfiguration;
import java.nio.ByteBuffer;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.testcontainers.postgresql.PostgreSQLContainer;

@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "lalo.realtime.allowed-origins=https://app.example.test")
@Import({PostgresTestConfiguration.class, ValkeyTestConfiguration.class, TestIssuerConfiguration.class})
class HandshakeIT {
    @LocalServerPort
    int port;

    @Autowired
    StringRedisTemplate redis;

    private String token;
    private String ticket;

    @BeforeEach
    void issue(@Autowired TestIssuer issuer) {
        var subject = UUID.randomUUID().toString();
        token = issuer.token(c -> c.subject(subject).claim("email", subject + "@example.test"));
        ticket = RealtimeClient.ticket(port, token);
    }

    @Test
    void readyUsesCurrentOrganizationsAndConsumesTicketOnce() throws Exception {
        var org = RealtimeClient.organization(port, token);
        try (var client = new RealtimeClient(port, ticket, "Authorization", "Bearer invalid")) {
            assertThat(client.ready().get(0).asString()).isEqualTo(org);
            assertThat(redis.hasKey(ticketKey(ticket))).isFalse();
            assertThat(upgrade(port, "?ticket=" + ticket, "")).isEqualTo(401);
        }
    }

    @Test
    void onlyOneConcurrentUpgradeWins() throws Exception {
        try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
            var a = pool.submit(() -> upgrade(port, "?ticket=" + ticket, ""));
            var b = pool.submit(() -> upgrade(port, "?ticket=" + ticket, ""));
            assertThat(List.of(a.get(), b.get())).containsExactlyInAnyOrder(101, 401);
        }
    }

    @Test
    void expired() throws Exception {
        redis.expire(ticketKey(ticket), Duration.ofMillis(1));
        await().until(() -> !redis.hasKey(ticketKey(ticket)));
        assertThat(upgrade(port, "?ticket=" + ticket, "")).isEqualTo(401);
    }

    @Test
    void malformedMissingAndRepeated() throws Exception {
        for (String query : List.of(
                "",
                "?ticket=",
                "?ticket=bad",
                "?ticket=" + ticket + "&ticket=" + ticket,
                "?ticket=" + "A".repeat(42) + "B",
                "?ticket=" + "A".repeat(43))) {
            assertThat(upgrade(port, query, "")).isEqualTo(401);
        }
        assertThat(redis.hasKey(ticketKey(ticket))).isTrue();
    }

    @Test
    void disabled(@Autowired PostgreSQLContainer db) throws Exception {
        var user = redis.opsForValue().get(ticketKey(ticket));
        new OwnerJdbc(db)
                .client()
                .sql("update iam.identity_link set status='DISABLED' where user_id=?")
                .param(UUID.fromString(user))
                .update();
        assertThat(upgrade(port, "?ticket=" + ticket, "")).isEqualTo(401);
        assertThat(redis.hasKey(ticketKey(ticket))).isFalse();
    }

    @Test
    void validatesOriginBeforeRedemptionAndKeepsEmptyMembershipsOpen() throws Exception {
        for (String origin : List.of(
                "null",
                "*",
                "bad",
                "https://evil.example",
                "http://127.0.0.1:" + port,
                "https://app.example.test\r\nOrigin: https://app.example.test")) {
            assertThat(upgrade(port, "?ticket=" + ticket, "Origin: " + origin + "\r\n"))
                    .isEqualTo(403);
        }
        try (var client = new RealtimeClient(port, ticket, "Origin", "https://app.example.test")) {
            assertThat(client.ready().size()).isZero();
            assertThat(client.closed.isDone()).isFalse();
        }
    }

    @Test
    void noCompression() throws Exception {
        assertThat(upgrade(port, "?ticket=" + ticket, "Sec-WebSocket-Extensions: permessage-deflate\r\n"))
                .isEqualTo(101);
    }

    @Test
    void rejectsReassembledDataByByteLength() {
        for (int extra : List.of(0, 1)) {
            int expected = extra == 0 ? 1003 : 1009;
            try (var client = new RealtimeClient(port, RealtimeClient.ticket(port, token))) {
                client.ready();
                client.socket.sendText("é".repeat(1024), false).join();
                client.socket
                        .sendText("é".repeat(1024) + "a".repeat(extra), true)
                        .join();
                assertThat(client.closeCode()).isEqualTo(expected);
            }
            try (var client = new RealtimeClient(port, RealtimeClient.ticket(port, token))) {
                client.ready();
                client.socket.sendBinary(ByteBuffer.allocate(2048), false).join();
                client.socket
                        .sendBinary(ByteBuffer.allocate(2048 + extra), true)
                        .join();
                assertThat(client.closeCode()).isEqualTo(expected);
            }
        }
    }
}
