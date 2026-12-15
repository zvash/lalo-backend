package com.lalo.chat;

import com.lalo.shared.ConversationId;
import com.lalo.shared.OrgId;
import com.lalo.shared.UserId;
import java.util.List;

/** Chat's read API for other modules (TRD 6.4, ADR-020). Reads current data on every call. Callers check
 *  AccessPolicy first: this API does not check organization membership. */
public interface ConversationAccess {
    int MAX_IDS = 10_000;

    /** Active conversations with an active row for this user, newest activity first, at most MAX_IDS. */
    List<ConversationId> activeConversationIds(OrgId orgId, UserId userId);

    /** Check one active conversation directly, even if it falls outside the list limit. */
    boolean isParticipant(OrgId orgId, UserId userId, ConversationId conversationId);
}
