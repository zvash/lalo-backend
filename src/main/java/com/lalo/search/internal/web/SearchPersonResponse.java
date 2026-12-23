package com.lalo.search.internal.web;

import com.lalo.shared.NameDocs;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

/** Same shape as the people of a history page: ACTIVE with names, REMOVED with null names (ORG-19). */
record SearchPersonResponse(
        UUID userId,
        @Nullable String username,

        @Schema(
                types = {"string", "null"},
                description = NameDocs.NICKNAME)
        @Nullable
        String nickname,

        String status) {
    @Override
    public String toString() {
        return "SearchPersonResponse[redacted]";
    }
}
