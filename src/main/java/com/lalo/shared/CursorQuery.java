package com.lalo.shared;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Size;
import org.jspecify.annotations.Nullable;

/** Bind with {@code @ParameterObject @Valid CursorQuery} on cursor-paginated endpoints (TRD §9.1). */
public record CursorQuery(
        @Nullable @Size(max = MAX_CURSOR_LENGTH) @Schema(description = "Use nextCursor from the previous page.")
        String cursor,

        @Nullable @Min(1) @Max(100) @Schema(defaultValue = "50")
        Integer limit) {
    public static final int DEFAULT_LIMIT = 50;
    public static final int MAX_CURSOR_LENGTH = 512;

    public int limitOrDefault() {
        return limit == null ? DEFAULT_LIMIT : limit;
    }

    @Override
    public String toString() {
        return "CursorQuery[limit=" + limit + "]";
    }
}
