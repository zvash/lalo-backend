package comms.search.internal.query;

import java.util.Set;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

record MessagePosition(
        int v,
        String kind,
        String sort,
        UUID workspaceId,
        String query,
        @Nullable Double score,
        long createdAt,
        UUID conversationId,
        long seq) {
    MessagePosition {
        if (v != 1
                || !"messages".equals(kind)
                || !Set.of("relevance", "date").contains(sort)
                || !SearchCursors.DIGEST.matcher(query).matches()
                || createdAt < 0
                || seq < 1
                || (score == null) != sort.equals("date")
                || score != null && (!Double.isFinite(score) || score < 0))
            throw new IllegalArgumentException("Invalid position");
    }
}
