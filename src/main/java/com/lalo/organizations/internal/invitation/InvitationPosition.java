package com.lalo.organizations.internal.invitation;

import java.time.Instant;
import java.util.*;

public record InvitationPosition(int version, String sort, UUID orgId, Instant createdAt, UUID id) {
    public InvitationPosition {
        if (version != 1 || !"createdAtDesc".equals(sort)) throw new IllegalArgumentException();
        Objects.requireNonNull(orgId);
        Objects.requireNonNull(createdAt);
        Objects.requireNonNull(id);
    }
}
