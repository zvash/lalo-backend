package fixture.events;

import java.util.UUID;

public record SecretProbeEvent(UUID id, String body) {
    @Override
    public String toString() {
        return "SecretProbeEvent[id=" + id + "]";
    }
}
