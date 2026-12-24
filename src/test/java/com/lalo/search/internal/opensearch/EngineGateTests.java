package com.lalo.search.internal.opensearch;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.lalo.search.internal.SearchProperties;
import com.lalo.search.internal.index.MissingIndexException;
import com.lalo.search.internal.index.SearchUnavailableException;
import fixture.time.MutableClock;
import java.io.IOException;
import java.net.URI;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import org.opensearch.client.opensearch._types.ErrorResponse;
import org.opensearch.client.opensearch._types.OpenSearchException;

class EngineGateTests {
    private final MutableClock clock = new MutableClock();
    private final AtomicInteger calls = new AtomicInteger();
    private final EngineGate gate = new EngineGate(clock, settings());

    static SearchProperties settings() {
        return new SearchProperties(
                List.of(URI.create("http://localhost:9200")),
                null,
                null,
                null,
                Duration.ofSeconds(1),
                Duration.ofSeconds(2),
                Duration.ofSeconds(2),
                Duration.ofSeconds(60),
                Duration.ofSeconds(5),
                500,
                new SearchProperties.Reconciliation(7, Duration.ofMinutes(10)));
    }

    @Test
    void queryBackoff() {
        var queries = new EngineGate(clock, settings(), EngineGate.Mode.QUERIES);
        assertThatThrownBy(() -> queries.call(this::broken)).isInstanceOf(SearchUnavailableException.class);
        clock.advance(Duration.ofMillis(3900));
        assertThatThrownBy(() -> queries.call(this::broken))
                .isInstanceOfSatisfying(SearchUnavailableException.class, e -> assertThat(e.retryAfter())
                        .isEqualTo(Duration.ofSeconds(2)));
        assertThat(calls).hasValue(1);
        assertThat(gate.call(() -> true)).isTrue();
    }

    @Test
    void slowReplyFailsAlone() throws Exception {
        try (var socket = new java.net.ServerSocket(0, 1, java.net.InetAddress.getByName("127.0.0.1"))) {
            var s = settings();
            var local = new SearchProperties(
                    List.of(URI.create("http://127.0.0.1:" + socket.getLocalPort())),
                    null,
                    null,
                    null,
                    s.connectTimeout(),
                    s.responseTimeout(),
                    Duration.ofMillis(200),
                    s.adminTimeout(),
                    s.backoff(),
                    s.batchSize(),
                    s.reconciliation());
            var configuration = new OpenSearchClientConfiguration();
            var queries = new EngineGate(clock, local, EngineGate.Mode.QUERIES);
            try (var transport = configuration.openSearchTransport(local, null)) {
                var client = configuration.searchQueries(transport, local);
                var accept = java.util.concurrent.CompletableFuture.supplyAsync(() -> {
                    try {
                        return socket.accept();
                    } catch (IOException e) {
                        throw new java.io.UncheckedIOException(e);
                    }
                });
                assertThatThrownBy(() -> queries.call(() -> client.info()))
                        .isInstanceOf(SearchUnavailableException.class);
                accept.get(2, java.util.concurrent.TimeUnit.SECONDS).close();
                assertThat(queries.call(() -> true)).isTrue();
            }
        }
    }

    private String broken() throws IOException {
        calls.incrementAndGet();
        throw new IOException("connection refused");
    }

    @Test
    void refusesCallsForAMomentAfterAConnectionFailure() {
        assertThatThrownBy(() -> gate.call(this::broken)).isInstanceOf(SearchUnavailableException.class);
        assertThatThrownBy(() -> gate.call(this::broken)).isInstanceOf(SearchUnavailableException.class);
        assertThat(calls).hasValue(1);
        clock.advance(Duration.ofSeconds(5));
        assertThat(gate.call(() -> "ok")).isEqualTo("ok");
        assertThat(gate.call(() -> "ok")).isEqualTo("ok");
    }

    @Test
    void onlyOneCallTriesAgain() {
        assertThatThrownBy(() -> gate.call(this::broken)).isInstanceOf(SearchUnavailableException.class);
        clock.advance(Duration.ofSeconds(5));
        var inner = new AtomicInteger();
        gate.call(() -> {
            // A second worker arrives while the first one waits for the engine.
            assertThatThrownBy(() -> gate.call(inner::incrementAndGet)).isInstanceOf(SearchUnavailableException.class);
            return "ok";
        });
        assertThat(inner).hasValue(0);
        assertThat(gate.call(inner::incrementAndGet)).isOne();
    }

    @Test
    void anAnswerNeverClosesTheGateOrLeaksItsReason() {
        assertThatThrownBy(() -> gate.call(() -> answer(404, "index_not_found_exception")))
                .isInstanceOf(MissingIndexException.class);
        for (int status : new int[] {429, 503})
            assertThatThrownBy(() -> gate.call(() -> answer(status, "rejected")))
                    .isInstanceOf(SearchUnavailableException.class)
                    .hasMessageNotContaining("message text")
                    .hasNoCause();
        assertThatThrownBy(() -> gate.call(() -> answer(400, "mapper_parsing_exception")))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("mapper_parsing_exception")
                .hasMessageNotContaining("message text")
                .hasNoCause();
        assertThat(gate.call(() -> "ok")).isEqualTo("ok");
    }

    private static String answer(int status, String type) {
        throw new OpenSearchException(ErrorResponse.of(response ->
                response.status(status).error(error -> error.type(type).reason("message text"))));
    }
}
