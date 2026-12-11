package com.lalo.shared;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;
import org.jspecify.annotations.Nullable;

/**
 * JSON response for cursor-paginated endpoints (TRD 9.1).
 *
 * @param items the items of this page. An empty list when nothing matches
 * @param nextCursor opaque cursor for the next page. {@code null} on the last page and always written to JSON
 * @param <T> the response DTO type of one item
 */
public record CursorPage<T>(
        List<T> items,
        @JsonInclude(JsonInclude.Include.ALWAYS) @Nullable String nextCursor) {
    public CursorPage {
        items = List.copyOf(items);
    }
}
