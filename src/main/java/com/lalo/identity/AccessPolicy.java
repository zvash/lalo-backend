package com.lalo.identity;

import com.lalo.shared.OrgId;
import com.lalo.shared.UserId;

public interface AccessPolicy {
    /**
     * Returns normally when the user is an active member whose role grants the permission. Otherwise throws
     * ApiException: 404 ORGANIZATION_NOT_FOUND (unknown, hidden or never joined), 403 NOT_A_MEMBER (left or
     * removed) or 403 FORBIDDEN (active without the permission). Reads current data on every call.
     */
    void check(UserId userId, OrgId orgId, Permission permission);
}
