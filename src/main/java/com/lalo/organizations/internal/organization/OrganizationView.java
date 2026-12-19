package com.lalo.organizations.internal.organization;

import com.lalo.organizations.events.MemberRole;
import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

public record OrganizationView(
        UUID id,
        String name,
        String slug,
        @Nullable String description,
        Instant createdAt,
        MemberRole role,
        String username,
        @org.jspecify.annotations.Nullable String nickname) {
    @Override
    public String toString() {
        return "OrganizationView[<redacted>]";
    }
}
