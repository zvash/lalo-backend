package com.lalo.shared;

import java.time.Clock;
import java.util.Objects;
import java.util.UUID;
import java.util.random.RandomGenerator;
import org.springframework.util.IdGenerator;

/**
 * UUIDv7 with a 12-bit counter in rand_a (RFC 9562 §§5.7, 6.2).
 * IDs increase in allocation order within this instance. Use seq for conversation order (ADR-006).
 */
public class UuidV7 implements IdGenerator {
    private static final int MAX_COUNTER = 0xFFF;

    private final Clock clock;
    private final RandomGenerator random;
    private long lastMillis = -1;
    private int counter;

    public UuidV7(Clock clock, RandomGenerator random) {
        this.clock = Objects.requireNonNull(clock, "clock");
        this.random = Objects.requireNonNull(random, "random");
    }

    @Override
    public synchronized UUID generateId() {
        long millis = Math.max(clock.millis(), lastMillis);
        if (millis == lastMillis && counter == MAX_COUNTER) {
            millis++;
        }
        if (millis < 0 || millis > 0xFFFF_FFFF_FFFFL) {
            throw new IllegalStateException("Timestamp is outside the UUIDv7 range");
        }
        if (millis != lastMillis) {
            // Start in the lower half so at least 2,048 increments fit before overflow.
            counter = random.nextInt(0x800);
            lastMillis = millis;
        } else {
            counter++;
        }

        long msb = (millis << 16) | 0x7000L | counter;
        long lsb = (random.nextLong() & 0x3FFF_FFFF_FFFF_FFFFL) | 0x8000_0000_0000_0000L;
        return new UUID(msb, lsb);
    }
}
