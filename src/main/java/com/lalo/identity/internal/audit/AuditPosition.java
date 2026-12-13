package com.lalo.identity.internal.audit;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

public record AuditPosition(int version, String sort, Instant occurredAt, UUID id) {
    public AuditPosition {
        if (version != 1
                || !"occurredAtDesc".equals(sort)
                || occurredAt.isBefore(Instant.EPOCH)
                || occurredAt.isAfter(Instant.parse("9999-12-31T23:59:59.999999Z"))
                || occurredAt.getNano() % 1000 != 0) throw new IllegalArgumentException("Invalid audit position");
        Objects.requireNonNull(id);
    }
}
