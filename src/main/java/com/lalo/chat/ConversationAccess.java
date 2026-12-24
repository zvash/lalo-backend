package com.lalo.chat;

import com.lalo.shared.ConversationId;
import com.lalo.shared.OrgId;
import com.lalo.shared.UserId;
import java.util.List;
import java.util.Optional;

/** Chat's read API for other modules (TRD 6.4, ADR-020). Reads current data on every call. Callers check
 *  AccessPolicy first: this API does not check organization membership. */
public interface ConversationAccess {
    int MAX_IDS = 10_000;

    /** Active conversations with an active row for this user, newest activity first, at most MAX_IDS. */
    List<ConversationId> activeConversationIds(OrgId orgId, UserId userId);

    /** The DM of these two users when userId has an active row in it (TRD 8.9, the with filter). Empty for a missing,
     *  closed or foreign DM and for the same user twice. A DM survives the other person's exit (CHT-12). */
    Optional<ConversationId> directConversationId(OrgId orgId, UserId userId, UserId otherUserId);

    /** Check one active conversation directly, even if it falls outside the list limit. */
    boolean isParticipant(OrgId orgId, UserId userId, ConversationId conversationId);
}
