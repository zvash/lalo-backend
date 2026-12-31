package comms.identity;

import comms.shared.OrgId;
import comms.shared.UserId;
import comms.shared.WorkspaceId;

public interface AccessPolicy {
    /**
     * Returns normally when the user is an active member whose role grants the permission. Otherwise throws
     * ApiException: 404 ORGANIZATION_NOT_FOUND (unknown, hidden or never joined), 403 NOT_A_MEMBER (left or
     * removed) or 403 FORBIDDEN (active without the permission). Reads current data on every call.
     */
    void check(UserId userId, OrgId orgId, OrgPermission permission);
    /**
     * For field selection after the handler's permission check (TRD 12.3). Throws like check for unknown, hidden and
     * former memberships and propagates lookup failures. Returns false only for an active member whose role lacks the
     * permission.
     */
    boolean allows(UserId userId, OrgId orgId, OrgPermission permission);

    void check(UserId userId, WorkspaceId workspaceId, WorkspacePermission permission);

    boolean allows(UserId userId, WorkspaceId workspaceId, WorkspacePermission permission);
}
