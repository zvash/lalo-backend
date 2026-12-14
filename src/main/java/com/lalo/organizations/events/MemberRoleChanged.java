package com.lalo.organizations.events;

import com.lalo.shared.OrgId;
import com.lalo.shared.UserId;
import java.util.Objects;

public record MemberRoleChanged(OrgId orgId, UserId userId, MemberRole oldRole, MemberRole newRole) {
    public MemberRoleChanged {
        Objects.requireNonNull(orgId);
        Objects.requireNonNull(userId);
        Objects.requireNonNull(oldRole);
        Objects.requireNonNull(newRole);
    }
}
