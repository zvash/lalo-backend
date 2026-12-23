package com.lalo.search.internal.query;

import com.lalo.shared.UserId;
import java.util.List;
import org.jspecify.annotations.Nullable;

public record MessageResults(
        List<MessageHit> items,
        List<Person> people,
        @Nullable String nextCursor) {
    static final MessageResults EMPTY = new MessageResults(List.of(), List.of(), null);

    public record Person(
            UserId userId,
            @Nullable String username,
            @Nullable String nickname,
            String status) {
        @Override
        public String toString() {
            return "Person[redacted]";
        }
    }
}
