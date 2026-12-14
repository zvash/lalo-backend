package com.lalo.organizations.events;

import com.lalo.shared.OrgId;
import com.lalo.shared.UserId;
import java.util.Objects;

public record MemberJoined(OrgId orgId, UserId userId, MemberRole role) {
    public MemberJoined {
        Objects.requireNonNull(orgId);
        Objects.requireNonNull(userId);
        Objects.requireNonNull(role);
    }
}
