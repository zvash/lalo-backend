package fixture.events;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.scheduling.annotation.Async;

/** Fails the first {@code event.failures()} deliveries. Records each effect once, like an idempotent listener. */
public class ProbeListener {
    public static final String ID = "fixture.events.probe";

    private final Map<UUID, AtomicInteger> attempts = new ConcurrentHashMap<>();
    private final Set<UUID> seen = ConcurrentHashMap.newKeySet();
    private final List<UUID> effects = new CopyOnWriteArrayList<>();
    private volatile CountDownLatch gate = new CountDownLatch(0);

    @ApplicationModuleListener(id = ID)
    @Async("listenerExecutor")
    public void on(ProbeEvent event) throws InterruptedException {
        int attempt =
                attempts.computeIfAbsent(event.id(), id -> new AtomicInteger()).incrementAndGet();
        if (attempt <= event.failures()) {
            throw new IllegalStateException("probe failure");
        }
        if (!gate.await(20, TimeUnit.SECONDS)) {
            throw new IllegalStateException("Probe timed out");
        }
        if (seen.add(event.id())) { // a second delivery has no second effect
            effects.add(event.id());
        }
    }

    public void holdNextSuccess() {
        gate = new CountDownLatch(1);
    }

    public void release() {
        gate.countDown();
    }

    public int attempts(ProbeEvent event) {
        return attempts.getOrDefault(event.id(), new AtomicInteger()).get();
    }

    public List<UUID> effects() {
        return List.copyOf(effects);
    }

    public void reset() {
        attempts.clear();
        seen.clear();
        effects.clear();
        release();
    }
}
