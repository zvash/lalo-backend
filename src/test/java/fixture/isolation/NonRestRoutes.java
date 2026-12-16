package fixture.isolation;

import java.util.Map;

final class NonRestRoutes {
    record Route(String reason, String test) {}

    static final Map<String, Route> ROUTES = Map.of(
            "GET /v1/realtime",
            new Route("ADR-010 WebSocket upgrade with a one-time ticket", "com.lalo.RealtimeIsolationIT"));

    private NonRestRoutes() {}
}
