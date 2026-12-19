package com.lalo.organizations.internal.membership;

import com.lalo.organizations.events.MemberRole;
import java.time.Instant;
import java.util.UUID;

public record MyOrganization(
        UUID id,
        String name,
        String slug,
        MemberRole role,
        Instant joinedAt,
        String username,
        @org.jspecify.annotations.Nullable String nickname) {
    @Override
    public String toString() {
        return "MyOrganization[<redacted>]";
    }
}
