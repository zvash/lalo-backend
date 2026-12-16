package com.lalo.realtime.internal;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("lalo.realtime")
public record RealtimeProperties(Duration ticketTtl) {
    public RealtimeProperties {
        if (ticketTtl.compareTo(Duration.ofSeconds(1)) < 0) {
            throw new IllegalArgumentException("Ticket lifetime must be at least one second.");
        }
    }
}
