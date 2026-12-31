package comms.search.internal.index;

import comms.shared.WorkspaceId;
import java.time.Instant;
import java.util.List;
import org.jspecify.annotations.Nullable;

/** One row of search.index_state (TRD 7.2). The cursor is the last workspace that the rebuild finished. */
public record IndexState(
        IndexKind kind,
        int currentVersion,
        RebuildStatus status,
        @Nullable WorkspaceId cursor,
        Instant updatedAt) {

    public int nextVersion() {
        return currentVersion + 1;
    }

    /** Live indexing writes to both versions while a rebuild runs (TRD 11.4). */
    public List<Integer> writeVersions() {
        return status == RebuildStatus.RUNNING ? List.of(currentVersion, nextVersion()) : List.of(currentVersion);
    }
}
