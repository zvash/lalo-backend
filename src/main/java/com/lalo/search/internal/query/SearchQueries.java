package com.lalo.search.internal.query;

import com.lalo.shared.OrgId;
import com.lalo.shared.UserId;
import java.util.Optional;

/** Searches in the indexes of TRD 11.1. Only search.internal.opensearch implements it (TC-07). Every method throws
 *  SearchUnavailableException when the engine does not answer. */
public interface SearchQueries {
    /** Active members of one organization, best match first (TRD 11.3). */
    HitPage<MemberHit> members(MemberQuery query);

    /** Messages of the given conversations only. Callers never pass an empty list (TRD 8.9 step 4). */
    HitPage<MessageHit> messages(MessageQuery query);

    /** The user with this username in the member index of the organization (from:@username, TRD 11.3). */
    Optional<UserId> memberByUsername(OrgId org, String username);
}
