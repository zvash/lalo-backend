package comms.search.internal.query;

import comms.shared.UserId;
import comms.shared.WorkspaceId;
import java.util.Optional;

/** Searches in the indexes of TRD 11.1. Only search.internal.opensearch implements it (TC-07). Every method throws
 *  SearchUnavailableException when the engine does not answer. */
public interface SearchQueries {
    /** Active members of one workspace, best match first (TRD 11.3). */
    HitPage<MemberHit> members(MemberQuery query);

    /** Messages of the given conversations only. Callers never pass an empty list (TRD 8.9 step 4). */
    HitPage<MessageHit> messages(MessageQuery query);

    /** The user with this username in the member index of the workspace (from:@username, TRD 11.3). */
    Optional<UserId> memberByUsername(WorkspaceId workspace, String username);
}
