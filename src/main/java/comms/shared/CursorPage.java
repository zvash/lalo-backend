package comms.shared;

import com.fasterxml.jackson.annotation.JsonInclude;
import java.util.List;
import java.util.function.Function;
import org.jspecify.annotations.Nullable;

/**
 * JSON response for cursor-paginated endpoints (TRD 9.1).
 *
 * @param items the items of this page. An empty list when nothing matches
 * @param nextCursor opaque cursor for the next page. {@code null} on the last page and always written to JSON
 * @param <T> the response DTO type of one item
 */
@io.swagger.v3.oas.annotations.media.Schema(requiredProperties = {"items", "nextCursor"})
public record CursorPage<T>(
        List<T> items,

        @JsonInclude(JsonInclude.Include.ALWAYS)
        @io.swagger.v3.oas.annotations.media.Schema(types = {"string", "null"})
        @Nullable
        String nextCursor) {
    public CursorPage {
        items = List.copyOf(items);
    }

    @Override
    public String toString() {
        return "CursorPage[size=" + items.size() + "]";
    }

    /** Fetch up to limit + 1 ordered rows. Only the last returned row can supply the next position. */
    public static <R, T, P> CursorPage<T> fromLookahead(
            List<R> rows, int limit, Function<R, P> positionOf, Function<R, T> toDto, CursorCodec codec) {
        boolean more = rows.size() > limit;
        var page = more ? rows.subList(0, limit) : rows;
        return new CursorPage<>(
                page.stream().map(toDto).toList(), more ? codec.encode(positionOf.apply(page.getLast())) : null);
    }
}
