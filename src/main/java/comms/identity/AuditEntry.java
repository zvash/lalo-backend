package comms.identity;

import static comms.identity.AuditTargetType.*;

import comms.shared.OrgId;
import comms.shared.UserId;
import comms.shared.WorkspaceId;
import java.util.*;
import org.jspecify.annotations.Nullable;

/** Identifiers must come from authorized state. Account events have no organization. */
public record AuditEntry(
        AuditAction action,
        @Nullable OrgId orgId,
        @Nullable WorkspaceId workspaceId,
        @Nullable UserId actorUserId,
        @Nullable AuditTargetType targetType,
        @Nullable UUID targetId,
        Map<String, String> details,
        List<WorkspaceId> exitedWorkspaces) {
    public AuditEntry(
            AuditAction action,
            @Nullable OrgId orgId,
            @Nullable WorkspaceId workspaceId,
            @Nullable UserId actor,
            @Nullable AuditTargetType type,
            @Nullable UUID id,
            Map<String, String> details) {
        this(action, orgId, workspaceId, actor, type, id, details, List.of());
    }

    public AuditEntry(
            AuditAction action,
            @Nullable OrgId orgId,
            @Nullable UserId actor,
            @Nullable AuditTargetType type,
            @Nullable UUID id,
            Map<String, String> details) {
        this(action, orgId, null, actor, type, id, details);
    }

    public AuditEntry {
        exitedWorkspaces = List.copyOf(exitedWorkspaces);
        if (!exitedWorkspaces.isEmpty()
                && (workspaceId != null
                        || (action != AuditAction.MEMBER_LEFT && action != AuditAction.MEMBER_REMOVED)
                        || new HashSet<>(exitedWorkspaces).size() != exitedWorkspaces.size()))
            throw new IllegalArgumentException("Only organization exits can list workspaces.");
        if (workspaceId != null
                && (orgId == null
                        || !Set.of(
                                        AuditAction.WORKSPACE_CREATED,
                                        AuditAction.WORKSPACE_RENAMED,
                                        AuditAction.WORKSPACE_ROLE_CHANGED,
                                        AuditAction.WORKSPACE_JOINED_BY_ADMIN,
                                        AuditAction.MEMBER_USERNAME_CHANGED,
                                        AuditAction.MEMBER_ADDED,
                                        AuditAction.MEMBER_LEFT,
                                        AuditAction.MEMBER_REMOVED,
                                        AuditAction.USER_GROUP_DELETED)
                                .contains(action))) throw new IllegalArgumentException("Invalid workspace scope");
        Objects.requireNonNull(action);
        if ((targetType == null) != (targetId == null)) throw new IllegalArgumentException("Incomplete audit target");
        details = Map.copyOf(details);
        if (details.size() > 16
                || details.entrySet().stream()
                        .anyMatch(e -> !e.getKey().matches("[a-z][a-zA-Z0-9]*")
                                || e.getValue().contains("@")
                                || e.getValue().codePointCount(0, e.getValue().length()) > 200))
            throw new IllegalArgumentException("Invalid audit details");
        boolean sameUser = actorUserId != null && actorUserId.value().equals(targetId);
        boolean valid =
                switch (action) {
                    case SIGN_IN -> orgId == null && targetType == null && details.isEmpty();
                    case SIGN_IN_FAILED ->
                        orgId == null
                                && actorUserId == null
                                && (targetType == null || targetType == USER)
                                && details.isEmpty();
                    case PASSWORD_CHANGED ->
                        orgId == null
                                && (targetType == null || targetType == USER)
                                && (details.equals(Map.of("by", "OPERATOR"))
                                        ? actorUserId == null
                                        : details.isEmpty() && (sameUser || actorUserId == null && targetId == null));
                    case ACCOUNT_DISABLED -> orgId == null && targetType == USER && details.isEmpty();
                    case ORGANIZATION_CREATED, ORGANIZATION_SLUG_CHANGED ->
                        orgId != null
                                && actorUserId != null
                                && targetType == ORGANIZATION
                                && orgId.value().equals(targetId)
                                && details.isEmpty();
                    case WORKSPACE_CREATED, WORKSPACE_RENAMED ->
                        workspaceId != null
                                && actorUserId != null
                                && targetType == WORKSPACE
                                && workspaceId.value().equals(targetId)
                                && details.isEmpty();
                    case USER_GROUP_DELETED ->
                        workspaceId != null && actorUserId != null && targetType == USER_GROUP && details.isEmpty();
                    case MEMBER_ADDED, WORKSPACE_JOINED_BY_ADMIN ->
                        workspaceId != null
                                && actorUserId != null
                                && targetType == USER
                                && (action == AuditAction.MEMBER_ADDED || sameUser)
                                && details.isEmpty();
                    case ORG_ROLE_CHANGED, WORKSPACE_ROLE_CHANGED ->
                        (action == AuditAction.ORG_ROLE_CHANGED
                                        || workspaceId != null && !details.containsValue("OWNER"))
                                && orgId != null
                                && actorUserId != null
                                && targetType == USER
                                && details.keySet().equals(Set.of("from", "to"))
                                && ROLES.containsAll(details.values())
                                && !details.get("from").equals(details.get("to"));
                    case MEMBER_REMOVED ->
                        orgId != null
                                && targetType == USER
                                && (actorUserId != null && details.isEmpty()
                                        || details.equals(Map.of("reason", "ACCOUNT_DELETED")));
                    case MEMBER_LEFT, MEMBER_USERNAME_CHANGED ->
                        (action == AuditAction.MEMBER_LEFT || workspaceId != null)
                                && orgId != null
                                && targetType == USER
                                && sameUser
                                && details.isEmpty();
                    case INVITATION_CREATED, INVITATION_RESENT, INVITATION_REVOKED, INVITATION_ACCEPTED ->
                        orgId != null
                                && actorUserId != null
                                && targetType == INVITATION
                                && invitationDetails(details, targetId);
                };
        if (!valid) throw new IllegalArgumentException("Invalid audit entry");
    }

    private static final Set<String> ROLES = Set.of("OWNER", "ADMIN", "MEMBER");

    private static boolean invitationDetails(Map<String, String> details, UUID id) {
        return Set.of("role", "invitationId").containsAll(details.keySet())
                && Set.of("ADMIN", "MEMBER").contains(details.getOrDefault("role", ""))
                && id.toString().equals(details.getOrDefault("invitationId", id.toString()));
    }

    @Override
    public String toString() {
        return "AuditEntry[action=" + action + ", orgId=" + orgId + ", detailKeys=" + details.keySet() + "]";
    }
}
