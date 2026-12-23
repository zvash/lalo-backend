package com.lalo.search.internal.web;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.lalo.search.internal.query.MemberResults;
import java.util.List;
import org.jspecify.annotations.Nullable;

record MemberSearchResponse(
        List<MemberHitResponse> items,
        @JsonInclude(JsonInclude.Include.ALWAYS) @Nullable String nextCursor) {
    static MemberSearchResponse of(MemberResults page) {
        return new MemberSearchResponse(
                page.items().stream().map(MemberHitResponse::of).toList(), page.nextCursor());
    }

    @Override
    public String toString() {
        return "MemberSearchResponse[redacted]";
    }
}
