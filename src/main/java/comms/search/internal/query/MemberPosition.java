package comms.search.internal.query;

import java.util.UUID;

/** Version 1. query is a digest of the normalized query and filters (22 base64url characters). */
record MemberPosition(int v, String kind, UUID workspaceId, String query, double score, UUID userId) {
    MemberPosition {
        if (v != 1
                || !"members".equals(kind)
                || !SearchCursors.DIGEST.matcher(query).matches()
                || !Double.isFinite(score)
                || score < 0) throw new IllegalArgumentException("Invalid position");
    }
}
