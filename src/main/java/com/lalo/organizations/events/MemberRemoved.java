package com.lalo.organizations.events;

import com.lalo.shared.OrgId;
import com.lalo.shared.UserId;
import java.util.Objects;

public record MemberRemoved(OrgId orgId, UserId userId, RemovalReason reason) {
    public MemberRemoved {
        Objects.requireNonNull(orgId);
        Objects.requireNonNull(userId);
        Objects.requireNonNull(reason);
    }
}
