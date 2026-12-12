package com.lalo.shared;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Collections;
import java.util.Random;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.random.RandomGenerator;
import org.junit.jupiter.api.Test;

class UuidV7Tests {
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-08T09:30:00.123Z"), ZoneOffset.UTC);

    @Test
    void encodesTimestampVersionVariantAnd62RandomBits() {
        var ids = new UuidV7(CLOCK, () -> -1L);
        var id = ids.generateId();

        assertThat(id.version()).isEqualTo(7);
        assertThat(id.variant()).isEqualTo(2);
        assertThat(id.getMostSignificantBits() >>> 16).isEqualTo(CLOCK.millis());
        assertThat(id.getLeastSignificantBits()).isEqualTo(0xBFFF_FFFF_FFFF_FFFFL);
    }

    @Test
    void rejectsTimestampsThatWouldWrapThe48BitTimeField() {
        for (long millis : new long[] {-1, 1L << 48}) {
            var clock = Clock.fixed(Instant.ofEpochMilli(millis), ZoneOffset.UTC);
            var ids = new UuidV7(clock, new Random(42));
            assertThatIllegalStateException().isThrownBy(ids::generateId);
        }
    }

    @Test
    void generatesStrictlyIncreasingIdsInStringOrder() {
        var ids = new UuidV7(CLOCK, new Random(42));
        var previous = ids.generateId().toString();
        for (int i = 1; i < 100_000; i++) {
            var current = ids.generateId().toString();
            assertThat(current).isGreaterThan(previous);
            previous = current;
        }
    }

    @Test
    void advancesOneLogicalMillisecondAndReseedsWhenTheCounterOverflows() {
        var random = mock(RandomGenerator.class);
        when(random.nextInt(0x800)).thenReturn(0, 123);
        var ids = new UuidV7(CLOCK, random);

        for (int i = 0; i < 5_000; i++) {
            var id = ids.generateId();
            long millis = id.getMostSignificantBits() >>> 16;
            long counter = id.getMostSignificantBits() & 0xFFF;
            assertThat(millis).isEqualTo(i < 4096 ? CLOCK.millis() : CLOCK.millis() + 1);
            assertThat(counter).isEqualTo(i < 4096 ? i : 123 + i - 4096);
        }
    }

    @Test
    void keepsLogicalTimeDuringRollbackAndResumesWhenTheClockAdvances() {
        var clock = mock(Clock.class);
        long start = CLOCK.millis();
        when(clock.millis()).thenReturn(start, start - 5, start + 10);
        var ids = new UuidV7(clock, new Random(42));

        var first = ids.generateId();
        var second = ids.generateId();
        assertThat(second.toString()).isGreaterThan(first.toString());
        assertThat(second.getMostSignificantBits()).isEqualTo(first.getMostSignificantBits() + 1);
        assertThat(ids.generateId().getMostSignificantBits() >>> 16).isEqualTo(start + 10);
    }

    @Test
    void concurrentAllocationsAreUniqueEvenWithIdenticalRandomBits() throws Exception {
        var ids = new UuidV7(CLOCK, () -> 0L);
        var generated = ConcurrentHashMap.<UUID>newKeySet();
        Callable<Void> generateBatch = () -> {
            for (int i = 0; i < 50_000; i++) {
                generated.add(ids.generateId());
            }
            return null;
        };
        try (var pool = Executors.newFixedThreadPool(8)) {
            for (var task : pool.invokeAll(Collections.nCopies(8, generateBatch))) {
                task.get();
            }
        }
        assertThat(generated).hasSize(400_000);
    }
}
