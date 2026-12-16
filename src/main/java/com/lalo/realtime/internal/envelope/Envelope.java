package com.lalo.realtime.internal.envelope;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

public record Envelope<T>(
        String type, UUID eventId, @Nullable UUID orgId, Instant occurredAt, T data) {
    public record Ready(long heartbeatIntervalMs, List<UUID> organizationIds) {}
}
