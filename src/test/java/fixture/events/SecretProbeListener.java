package fixture.events;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;
import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.scheduling.annotation.Async;

public class SecretProbeListener {
    public static final String ID = "fixture.events.secret";
    public static final String FAILURE = "private-failure-" + UUID.randomUUID();
    public static final String CAUSE = "private-cause-" + UUID.randomUUID();

    private final AtomicBoolean fail = new AtomicBoolean(true);
    private final List<SecretProbeEvent> completed = new CopyOnWriteArrayList<>();

    @Async("listenerExecutor")
    @ApplicationModuleListener(id = ID)
    public void on(SecretProbeEvent event) {
        if (fail.getAndSet(false)) {
            throw new IllegalStateException(FAILURE, new IllegalArgumentException(CAUSE));
        }
        completed.add(event);
    }

    public List<SecretProbeEvent> completed() {
        return List.copyOf(completed);
    }
}
