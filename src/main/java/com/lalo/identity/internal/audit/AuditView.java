package com.lalo.identity.internal.audit;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

public record AuditView(
        UUID id,
        Instant occurredAt,
        String action,
        @Nullable UUID actorUserId,
        @Nullable String targetType,
        @Nullable UUID targetId,
        Map<String, String> details) {
    public AuditView {
        details = Map.copyOf(details);
    }

    AuditPosition position() {
        return new AuditPosition(1, "occurredAtDesc", occurredAt, id);
    }

    @Override
    public String toString() {
        return "AuditView[id=" + id + "]";
    }
}
