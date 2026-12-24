package com.lalo.search.internal.index;

import java.time.Duration;

public class SearchUnavailableException extends RuntimeException {
    private final Duration retryAfter;

    public SearchUnavailableException(String message) {
        this(message, Duration.ofSeconds(1));
    }

    /** The wait is rounded up to whole seconds, at least one (TRD 9.6 rounds the same way). */
    public SearchUnavailableException(String message, Duration retryAfter) {
        super(message);
        this.retryAfter =
                Duration.ofSeconds(Math.max(1, retryAfter.getSeconds() + (retryAfter.getNano() == 0 ? 0 : 1)));
    }

    public SearchUnavailableException(String message, Throwable cause) {
        super(message, cause);
        retryAfter = Duration.ofSeconds(1);
    }

    public Duration retryAfter() {
        return retryAfter;
    }
}
