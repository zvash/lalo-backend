package com.lalo.search.internal.web;

import static com.fasterxml.jackson.annotation.JsonInclude.Include.NON_NULL;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.lalo.search.internal.query.MemberField;
import com.lalo.search.internal.query.MemberHit;
import com.lalo.shared.NameDocs;
import io.swagger.v3.oas.annotations.media.ArraySchema;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;
import org.jspecify.annotations.Nullable;

/** Highlights cover whole words (F4). email only for Owners and Admins. */
record MemberHighlightsResponse(
        @JsonInclude(NON_NULL) @Nullable List<TextPartResponse> username,

        @ArraySchema(arraySchema = @Schema(description = "Nickname highlights. " + NameDocs.NICKNAME_RULE))
        @JsonInclude(NON_NULL)
        @Nullable
        List<TextPartResponse> nickname,

        @JsonInclude(NON_NULL) @Nullable List<TextPartResponse> email) {
    static MemberHighlightsResponse of(MemberHit h) {
        return new MemberHighlightsResponse(
                parts(h, MemberField.USERNAME),
                parts(h, MemberField.NICKNAME),
                h.email() == null ? null : parts(h, MemberField.EMAIL));
    }

    private static @Nullable List<TextPartResponse> parts(MemberHit h, MemberField field) {
        var p = h.highlights().get(field);
        return p == null || p.isEmpty()
                ? null
                : p.stream().map(TextPartResponse::of).toList();
    }

    @Override
    public String toString() {
        return "MemberHighlightsResponse[redacted]";
    }
}
