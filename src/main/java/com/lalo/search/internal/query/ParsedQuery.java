package com.lalo.search.internal.query;

import java.time.Instant;
import java.util.Set;
import org.jspecify.annotations.Nullable;

public record ParsedQuery(
        @Nullable String text,
        Set<String> usernames,
        @Nullable Instant notBefore,
        @Nullable Instant before) {
    @Override
    public String toString() {
        return "ParsedQuery[redacted]";
    }
}
