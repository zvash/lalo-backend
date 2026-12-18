package com.lalo.chat.internal.store;

import io.micrometer.core.instrument.MeterRegistry;
import java.util.function.Supplier;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

@Component
class LockTimings {
    private final MeterRegistry meters;
    private final boolean enabled;

    LockTimings(MeterRegistry meters, Environment env) {
        this.meters = meters;
        enabled = env.matchesProfiles("local") && env.getProperty("lalo.load.timings", Boolean.class, false);
    }

    <T> T measure(String lock, Supplier<T> operation) {
        return enabled ? meters.timer("lalo.load.lock.wait", "lock", lock).record(operation) : operation.get();
    }
}
