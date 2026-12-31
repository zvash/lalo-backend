package comms.search.internal.web;

import com.fasterxml.jackson.annotation.JsonInclude;
import comms.search.internal.query.MemberResults;
import java.util.List;
import org.jspecify.annotations.Nullable;

@io.swagger.v3.oas.annotations.media.Schema(requiredProperties = {"items", "nextCursor"})
record MemberSearchResponse(
        List<MemberHitResponse> items,

        @JsonInclude(JsonInclude.Include.ALWAYS)
        @io.swagger.v3.oas.annotations.media.Schema(types = {"string", "null"})
        @Nullable
        String nextCursor) {
    static MemberSearchResponse of(MemberResults page) {
        return new MemberSearchResponse(
                page.items().stream().map(MemberHitResponse::of).toList(), page.nextCursor());
    }

    @Override
    public String toString() {
        return "MemberSearchResponse[redacted]";
    }
}
