package fixture.events;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.scheduling.annotation.Async;

public class DurableProbe {
    public static final String ID = "fixture.events.durable";

    public record Delivery(UUID operation, int sequence) {}

    private final JdbcClient jdbc;
    private final AtomicInteger attempts = new AtomicInteger();

    public DurableProbe(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    @ApplicationModuleListener(id = ID)
    @Async("listenerExecutor")
    public void on(Delivery delivery) {
        attempts.incrementAndGet();
        jdbc.sql("insert into public.fixture_effect(operation_id) values (?) on conflict do nothing")
                .param(delivery.operation())
                .update();
    }

    public int attempts() {
        return attempts.get();
    }
}
