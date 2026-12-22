package com.lalo.search.internal.index;

/** The search engine did not answer or refused work for now. The registry or the next job run retries. */
public class SearchUnavailableException extends RuntimeException {
    public SearchUnavailableException(String message) {
        super(message);
    }

    public SearchUnavailableException(String message, Throwable cause) {
        super(message, cause);
    }
}
