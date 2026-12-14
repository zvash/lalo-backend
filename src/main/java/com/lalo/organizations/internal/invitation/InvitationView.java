package com.lalo.organizations.internal.invitation;

import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

public record InvitationView(
        UUID id,
        String email,
        InvitationRole role,
        InvitationStatus status,
        UUID invitedBy,
        Instant createdAt,
        Instant lastSentAt,
        Instant expiresAt,
        @Nullable Instant acceptedAt,
        @Nullable UUID acceptedBy) {
    @Override
    public String toString() {
        return "InvitationView[redacted]";
    }
}
