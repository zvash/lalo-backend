package com.lalo.search.internal.opensearch;

import com.lalo.search.internal.SearchProperties;
import com.lalo.search.internal.index.MissingIndexException;
import com.lalo.search.internal.index.SearchUnavailableException;
import java.io.IOException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.concurrent.atomic.AtomicBoolean;
import org.jspecify.annotations.Nullable;
import org.opensearch.client.opensearch._types.OpenSearchException;
import org.springframework.stereotype.Component;

/** After a connection failure or timeout, refuse further calls for a moment, then let one call try again. Two listener
 *  workers serve the whole instance (TQ-07), so a dead search engine must not hold both and stop real-time delivery
 *  (Q7). */
@Component
class EngineGate {
    interface Call<T> {
        T run() throws IOException;
    }

    private final Clock clock;
    private final Duration backoff;
    private final AtomicBoolean probing = new AtomicBoolean();
    private volatile @Nullable Instant closedUntil; // null while the engine answers

    EngineGate(Clock clock, SearchProperties settings) {
        this.clock = clock;
        this.backoff = settings.backoff();
    }

    <T> T call(Call<T> call) {
        var until = closedUntil;
        if (until == null) return answer(call);
        if (clock.instant().isBefore(until) || !probing.compareAndSet(false, true))
            throw new SearchUnavailableException("The search engine did not answer a moment ago");
        try {
            return answer(call);
        } finally {
            probing.set(false);
        }
    }

    private <T> T answer(Call<T> call) {
        try {
            var result = call.run();
            closedUntil = null;
            return result;
        } catch (OpenSearchException answer) {
            closedUntil = null;
            // The engine answered. Keep its error type only: the reason can quote document text.
            if (answer.status() == 404
                    && "index_not_found_exception".equals(answer.error().type())) throw new MissingIndexException();
            if (answer.status() == 429 || answer.status() >= 500)
                throw new SearchUnavailableException("The search engine refused the request: "
                        + answer.error().type());
            throw new IllegalStateException(
                    "The search engine rejected the request: " + answer.error().type());
        } catch (IOException failure) {
            closedUntil = clock.instant().plus(backoff);
            throw new SearchUnavailableException("The search engine did not answer", failure);
        }
    }
}
