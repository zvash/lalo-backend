package com.lalo.organizations.internal.membership;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

public record MyOrganizationPosition(int version, String sort, Instant joinedAt, UUID id) {
    public MyOrganizationPosition {
        if (version != 1
                || !"joinedAtAsc".equals(sort)
                || joinedAt.isBefore(Instant.EPOCH)
                || joinedAt.isAfter(Instant.parse("9999-12-31T23:59:59.999999Z"))
                || joinedAt.getNano() % 1000 != 0) throw new IllegalArgumentException("Invalid organization position");
        Objects.requireNonNull(id);
    }
}
