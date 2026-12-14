package com.lalo.organizations.internal.invitation;

import static com.lalo.organizations.internal.OrganizationsErrorCode.*;

import com.lalo.shared.ApiException;
import java.util.Map;

final class InvitationRules {
    static ApiException notFound() {
        return new ApiException(INVITATION_NOT_FOUND);
    }

    static byte[] hash(String token) {
        return InvitationTokens.hashOf(token).orElseThrow(InvitationRules::notFound);
    }

    static void requirePending(TokenMatch match) {
        switch (match.status()) {
            case REVOKED -> throw notFound();
            case ACCEPTED -> throw new ApiException(INVITATION_ALREADY_USED);
            case EXPIRED -> throw new ApiException(INVITATION_EXPIRED, "Ask for a new invitation.", Map.of(), null);
            case PENDING -> {}
        }
    }

    static void requireResendable(StoredInvitation row, java.time.Instant at) {
        if (row.status() != InvitationStatus.PENDING) throw new ApiException(INVITATION_NOT_PENDING);
        if (row.sendNumber() >= 5) throw new ApiException(INVITATION_SEND_LIMIT);
        var next = row.lastSentAt().plusSeconds(300);
        if (next.isAfter(at)) throw ApiException.rateLimited(java.time.Duration.between(at, next));
    }
}
