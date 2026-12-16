package com.lalo.realtime.internal.web;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;

@Schema(name = "RealtimeTicket")
record TicketResponse(
        @Schema(pattern = "^[A-Za-z0-9_-]{43}$", requiredMode = Schema.RequiredMode.REQUIRED)
        String ticket,

        @Schema(requiredMode = Schema.RequiredMode.REQUIRED) Instant expiresAt) {
    @Override
    public String toString() {
        return "TicketResponse[ticket=<redacted>, expiresAt=" + expiresAt + "]";
    }
}
