package com.lalo.realtime.internal.envelope;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.UUID;

final class EventIds {
    private EventIds() {}

    static UUID of(EventType type, Object... parts) {
        var key = new StringBuilder("lalo.realtime.v1|").append(type.wire());
        for (var part : parts) key.append('|').append(part);
        try {
            var bytes =
                    MessageDigest.getInstance("SHA-256").digest(key.toString().getBytes(StandardCharsets.UTF_8));
            var buffer = ByteBuffer.wrap(bytes);
            return new UUID(
                    (buffer.getLong() & 0xffffffffffff0fffL) | 0x8000L,
                    (buffer.getLong() & 0x3fffffffffffffffL) | Long.MIN_VALUE);
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }
}
