package com.lalo.organizations.internal.invitation;

import com.lalo.shared.OrgId;
import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

public record TokenMatch(
        OrgId orgId,
        UUID id,
        InvitationRole role,
        InvitationStatus status,
        @Nullable UUID acceptedBy,
        boolean sameEmail,
        String organizationName,
        String inviterName,
        Instant expiresAt) {
    @Override
    public String toString() {
        return "TokenMatch[redacted]";
    }
}
