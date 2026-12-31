package comms.organizations.internal.web;

import comms.organizations.internal.invitation.*;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

@io.swagger.v3.oas.annotations.media.Schema(
        requiredProperties = {
            "acceptedAt",
            "acceptedBy",
            "createdAt",
            "email",
            "expiresAt",
            "id",
            "invitedBy",
            "lastSentAt",
            "role",
            "status"
        })
record InvitationResponse(
        UUID id,
        String email,
        InvitationRole role,
        InvitationStatus status,
        UUID invitedBy,
        Instant createdAt,
        Instant lastSentAt,
        Instant expiresAt,
        @Schema(types = {"string", "null"}) @Nullable Instant acceptedAt,
        @Schema(types = {"string", "null"}) @Nullable UUID acceptedBy) {
    static InvitationResponse of(InvitationView v) {
        return new InvitationResponse(
                v.id(),
                v.email(),
                v.role(),
                v.status(),
                v.invitedBy(),
                v.createdAt(),
                v.lastSentAt(),
                v.expiresAt(),
                v.acceptedAt(),
                v.acceptedBy());
    }

    @Override
    public String toString() {
        return "InvitationResponse[redacted]";
    }
}
