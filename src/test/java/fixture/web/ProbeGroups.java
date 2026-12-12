package fixture.web;

import com.lalo.shared.ApiException;
import com.lalo.shared.ReplayAccess;
import jakarta.servlet.http.HttpServletRequest;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import org.jspecify.annotations.Nullable;
import org.springframework.web.servlet.HandlerMapping;

/** Test-only owner of group access and handler state. */
public class ProbeGroups implements ReplayAccess {
    private final Map<UUID, String> creators = new ConcurrentHashMap<>();
    private final AtomicInteger calls = new AtomicInteger();
    private final AtomicReference<Runnable> nextCall = new AtomicReference<>();

    public int calls() {
        return calls.get();
    }

    public void onNextCall(Runnable action) {
        nextCall.set(action);
    }

    UUID create(String user) {
        called();
        UUID id = UUID.randomUUID();
        creators.put(id, user);
        return id;
    }

    void add(UUID id, String user) {
        called();
        requireAccess(id, user);
    }

    public void removeCreator(UUID id) {
        creators.remove(id);
    }

    private void called() {
        calls.incrementAndGet();
        var action = nextCall.getAndSet(null);
        if (action != null) {
            action.run();
        }
    }

    private void requireAccess(UUID id, String user) {
        if (!user.equals(creators.get(id))) {
            throw new ApiException(ProbeErrorCode.CONVERSATION_NOT_FOUND);
        }
    }

    @Override
    public void check(HttpServletRequest request, int status, @Nullable String location, byte[] body) {
        var path = (Map<?, ?>) request.getAttribute(HandlerMapping.URI_TEMPLATE_VARIABLES_ATTRIBUTE);
        if (path.get("id") instanceof String target) {
            requireAccess(UUID.fromString(target), request.getUserPrincipal().getName());
        } else if (status == 201) {
            var returned = UUID.fromString(location.substring(location.lastIndexOf('/') + 1));
            requireAccess(returned, request.getUserPrincipal().getName());
        }
    }
}
