package fixture.identity;

import com.lalo.shared.ReplayAccess;
import jakarta.servlet.http.HttpServletRequest;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

public class AccessProbeThings implements ReplayAccess {
    private final ConcurrentHashMap<UUID, UUID> owners = new ConcurrentHashMap<>();
    public final AtomicInteger reads = new AtomicInteger(),
            replays = new AtomicInteger(),
            creates = new AtomicInteger();

    public UUID create(UUID org) {
        creates.incrementAndGet();
        var id = UUID.randomUUID();
        owners.put(id, org);
        return id;
    }

    Optional<UUID> find(UUID org, UUID id) {
        reads.incrementAndGet();
        return Optional.of(id).filter(i -> org.equals(owners.get(i)));
    }

    public void check(HttpServletRequest request, int status, String location, byte[] body) {
        replays.incrementAndGet();
    }
}
