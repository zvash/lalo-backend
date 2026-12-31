package comms.chat;

import comms.shared.ConversationId;
import comms.shared.UserId;
import comms.shared.WorkspaceId;
import java.util.List;
import java.util.Optional;

/** Chat's read API for other modules (TRD 6.4, ADR-020). Reads current data on every call. Callers check
 *  AccessPolicy first: this API does not check workspace membership. */
public interface ConversationAccess {
    int MAX_IDS = 10_000;

    /** Active conversations with an active row for this user, newest activity first, at most MAX_IDS. */
    List<ConversationId> activeConversationIds(WorkspaceId workspaceId, UserId userId);

    /** The DM of these two users when userId has an active row in it (TRD 8.9, the with filter). Empty for a missing,
     *  closed or foreign DM and for the same user twice. A DM survives the other person's exit (CHT-12). */
    Optional<ConversationId> directConversationId(WorkspaceId workspaceId, UserId userId, UserId otherUserId);

    /** Check one active conversation directly, even if it falls outside the list limit. */
    boolean isParticipant(WorkspaceId workspaceId, UserId userId, ConversationId conversationId);
}
