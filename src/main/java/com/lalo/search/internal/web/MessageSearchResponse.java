package com.lalo.search.internal.web;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.lalo.search.internal.query.MessageResults;
import java.util.List;
import org.jspecify.annotations.Nullable;

record MessageSearchResponse(
        List<MessageHitResponse> items,
        @JsonInclude(JsonInclude.Include.ALWAYS) @Nullable String nextCursor,
        List<SearchPersonResponse> people) {
    static MessageSearchResponse of(MessageResults page) {
        return new MessageSearchResponse(
                page.items().stream().map(MessageHitResponse::of).toList(),
                page.nextCursor(),
                page.people().stream()
                        .map(p -> new SearchPersonResponse(p.userId().value(), p.username(), p.nickname(), p.status()))
                        .toList());
    }

    @Override
    public String toString() {
        return "MessageSearchResponse[redacted]";
    }
}
