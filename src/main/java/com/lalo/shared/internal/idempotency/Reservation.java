package com.lalo.shared.internal.idempotency;

import java.util.UUID;
import org.jspecify.annotations.Nullable;

sealed interface Reservation {
    record Reserved(String key, String fingerprint, UUID owner) implements Reservation {
        String lease() {
            return fingerprint + ":" + owner;
        }
    }

    record Running(String fingerprint) implements Reservation {}

    record Done(
            String fingerprint,
            int status,
            @Nullable String contentType,
            @Nullable String location,
            byte[] body) implements Reservation {}

    record Unavailable() implements Reservation {}
}
