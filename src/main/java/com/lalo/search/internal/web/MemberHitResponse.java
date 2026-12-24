package com.lalo.search.internal.web;

import static com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.lalo.search.internal.query.MemberHit;
import com.lalo.shared.NameDocs;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

@Schema(
        description =
                "Show the nickname, or @username when the nickname is null or has fewer than 2 visible characters.")
record MemberHitResponse(
        UUID userId,
        String username,

        @Schema(
                types = {"string", "null"},
                description = NameDocs.NICKNAME)
        @Nullable
        String nickname,

        @Schema(description = "Only for Owners and Admins (ORG-07).") @JsonInclude(NON_NULL) @Nullable
        String email,

        MemberHighlightsResponse highlights) {
    static MemberHitResponse of(MemberHit h) {
        return new MemberHitResponse(
                h.userId().value(), h.username(), h.nickname(), h.email(), MemberHighlightsResponse.of(h));
    }

    @Override
    public String toString() {
        return "MemberHitResponse[redacted]";
    }
}
