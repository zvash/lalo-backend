package comms.search.internal.web;

import comms.search.internal.index.IndexState;
import comms.search.internal.index.RebuildStatus;
import java.time.Instant;
import org.jspecify.annotations.Nullable;

/** {@code targetVersion} is the version that a running rebuild fills. The rebuild is done when
 *  {@code currentVersion} equals it and {@code status} is IDLE. */
@io.swagger.v3.oas.annotations.media.Schema(
        requiredProperties = {"index", "alias", "currentVersion", "targetVersion", "status", "updatedAt"})
record SearchIndexResponse(
        String index,
        String alias,
        int currentVersion,

        @io.swagger.v3.oas.annotations.media.Schema(types = {"integer", "null"}) @Nullable
        Integer targetVersion,

        String status,
        Instant updatedAt) {
    static SearchIndexResponse of(IndexState state) {
        return new SearchIndexResponse(
                state.kind().key(),
                state.kind().alias(),
                state.currentVersion(),
                state.status() == RebuildStatus.RUNNING ? state.nextVersion() : null,
                state.status().name(),
                state.updatedAt());
    }
}
