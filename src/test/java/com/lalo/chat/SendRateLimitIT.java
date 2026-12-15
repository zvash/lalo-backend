package com.lalo.chat;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.*;
import org.springframework.http.ResponseEntity;

@DisplayName("CHT-13: message quota")
class SendRateLimitIT extends SendFixture {
    void limited(ResponseEntity<String> reply) {
        assertThat(reply.getHeaders().getFirst("Retry-After")).isEqualTo("1");
        assertThat(JSON.readTree(reply.getBody()).path("traceId").asString()).isNotBlank();
        assertThat(problem(reply, 429, "RATE_LIMITED").path("title").asString())
                .isEqualTo("Too many requests. Wait and try again.");
    }

    @Test
    void concurrentBurst() throws Exception {
        var barrier = new CyclicBarrier(11);
        try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
            var futures = new ArrayList<Future<ResponseEntity<String>>>();
            for (int i = 0; i < 11; i++)
                futures.add(pool.submit(() -> {
                    barrier.await();
                    return send(dm, UUID.randomUUID());
                }));
            int ok = 0;
            for (var f : futures) {
                var r = f.get();
                if (r.getStatusCode().value() == 201) ok++;
                else limited(r);
            }
            assertThat(ok).isEqualTo(10);
        }
        assertThat(events.posted(dm)).hasSize(10);
        assertThat(owner.sql("select last_seq from chat.conversation where id=?")
                        .param(dm)
                        .query(Long.class)
                        .single())
                .isEqualTo(10);
        assertThat(owner.sql("select count(*) from chat.message where conversation_id=?")
                        .param(dm)
                        .query(Long.class)
                        .single())
                .isEqualTo(10);
    }

    @Test
    void retriesAndRefill() {
        for (int i = 0; i < 10; i++) body(send(dm, key), i == 0 ? 201 : 200);
        var before = snapshot(dm);
        limited(send(dm, key));
        assertThat(snapshot(dm)).isEqualTo(before);
        body(b.send(org, dm, Map.of("clientMessageId", key, "text", "reply")), 201);
        await().atMost(java.time.Duration.ofSeconds(3))
                .until(() -> send(dm, UUID.randomUUID()).getStatusCode().value() == 201);
    }

    @Test
    void invalidAttemptsCount() {
        for (int i = 0; i < 10; i++) body(a.send(org, dm, Map.of("clientMessageId", key, "text", " ")), 400);
        limited(send(dm, key));
    }
}
