package comms.search.internal.index;

import comms.shared.UserId;
import comms.shared.WorkspaceId;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** The search engine behind this module (ADR-008, TC-07). Only the opensearch package implements it.
 *  Every method throws {@link SearchUnavailableException} when the engine does not answer. */
public interface SearchIndex {

    /** Apply each write to each index version in one request. A stale or repeated version changes nothing.
     *  Throws {@link MissingIndexException} when a version does not exist and never creates it. */
    void write(IndexKind kind, Collection<Integer> versions, List<IndexWrite> writes);

    /** Delete every document of the workspace from each index version. */
    void purge(IndexKind kind, Collection<Integer> versions, WorkspaceId workspaceId);

    /** Indexed messages per UTC day with {@code from <= created_at < to}. */
    Map<LocalDate, DayTotal> messagesByDay(int version, WorkspaceId workspaceId, Instant from, Instant to);

    /** Every user with a member document in this workspace. */
    Set<UserId> memberIds(int version, WorkspaceId workspaceId);
}
