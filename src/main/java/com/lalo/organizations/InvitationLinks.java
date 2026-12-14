package com.lalo.organizations;

import com.lalo.shared.OrgId;
import java.util.*;

/**
 * Issues a new one-time link for the latest send of a pending, unexpired invitation in an active organization
 * (TRD 8.2 step 4). Joins the caller's transaction. Returns empty when there is nothing to send.
 */
public interface InvitationLinks {
    Optional<InvitationLink> issueLink(OrgId orgId, UUID invitationId, int sendNumber);
}
