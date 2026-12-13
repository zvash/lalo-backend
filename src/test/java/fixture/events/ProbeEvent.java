package fixture.events;

import java.util.UUID;

public record ProbeEvent(UUID id, int failures) {
    public static ProbeEvent failingTimes(int failures) {
        return new ProbeEvent(UUID.randomUUID(), failures);
    }
}
