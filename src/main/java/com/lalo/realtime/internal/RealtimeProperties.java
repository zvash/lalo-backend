package com.lalo.realtime.internal;

import java.time.Duration;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.util.unit.DataSize;

@ConfigurationProperties("lalo.realtime")
public record RealtimeProperties(
        Duration ticketTtl,
        int maxSessionsPerUser,
        Duration sessionSlotTtl,
        List<String> allowedOrigins,
        DataSize maxInboundMessage,
        Duration slotRefreshInterval,
        Duration pingInterval,
        int missedPongs,
        Duration gateTtl) {
    public RealtimeProperties {
        allowedOrigins = List.copyOf(allowedOrigins);
        if (missedPongs < 1
                || missedPongs > 2
                || pingInterval.toMillis() < 1
                || pingInterval.toSeconds() > 25
                || gateTtl.toMillis() < 1
                || maxSessionsPerUser < 1
                || maxSessionsPerUser > 10
                || sessionSlotTtl.toMillis() < 1
                || sessionSlotTtl.compareTo(Duration.ofSeconds(60)) > 0
                || slotRefreshInterval.toMillis() < 1
                || slotRefreshInterval.compareTo(Duration.ofSeconds(25)) > 0
                || maxInboundMessage.toBytes() < 1
                || maxInboundMessage.toBytes() > 4096) {
            throw new IllegalArgumentException("Invalid real-time session limits.");
        }
        if (ticketTtl.compareTo(Duration.ofSeconds(1)) < 0) {
            throw new IllegalArgumentException("Ticket lifetime must be at least one second.");
        }
    }
}
