/**
 * Shared API contracts and web infrastructure.
 *
 * <h2>Resource visibility (TRD §§9.5, 12.3–12.4)</h2>
 * Identity checks the path organization before any resource lookup or replay. An unknown organization or a
 * caller who never belonged to it gets {@code 404 ORGANIZATION_NOT_FOUND}. A caller who left or was removed
 * from the organization gets {@code 403 NOT_A_MEMBER}.
 *
 * <p>Use {@link com.lalo.shared.Visibility#orNotFound} with the resource's own {@code *_NOT_FOUND} code.
 * Hidden and foreign resources must look the same as missing ones. Read conversations with one query scoped
 * to the organization, active conversation and current participant, such as
 * {@code findForParticipant(orgId, conversationId, userId)}. Missing, closed and inaccessible conversations
 * all return {@code 404 CONVERSATION_NOT_FOUND}, including after the caller leaves or is removed from a group.
 *
 * <p>For writes, lock the conversation, recheck participation and apply sender rights and {@code GroupPolicy}
 * inside the same transaction. Recheck current access before replaying a response. Only deny an action with
 * {@code 403 FORBIDDEN} or a reviewed group code when the caller can see the resource.
 */
@org.springframework.modulith.ApplicationModule(
        displayName = "Shared kernel",
        allowedDependencies = {})
package com.lalo.shared;
