package com.lalo.chat.internal.web;

import com.lalo.shared.CursorQuery;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import org.jspecify.annotations.Nullable;

record HistoryQuery(
        @Nullable @Min(1) @Schema(description = "Return messages with a lower sequence number.")
        Long beforeSeq,

        @Nullable @Min(0) @Schema(description = "Return messages with a higher sequence number, oldest first.")
        Long afterSeq,

        @Nullable @Min(1) @Max(100) @Schema(defaultValue = "50")
        Integer limit) {
    int limitOrDefault() {
        return limit == null ? CursorQuery.DEFAULT_LIMIT : limit;
    }
}
