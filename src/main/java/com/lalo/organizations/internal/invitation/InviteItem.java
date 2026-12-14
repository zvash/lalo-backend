package com.lalo.organizations.internal.invitation;

import java.time.Instant;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

public record InviteItem(
        String email,
        Result result,
        @Nullable UUID invitationId,
        @Nullable Instant expiresAt) {
    public enum Result {
        INVITED,
        ALREADY_MEMBER,
        ALREADY_INVITED
    }

    @Override
    public String toString() {
        return "InviteItem[redacted]";
    }
}
