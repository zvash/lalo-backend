package fixture.isolation;

import fixture.keycloak.DevKeycloak;
import java.time.*;
import java.util.*;

public interface TokenSource {
    String token(Actor actor);

    static TokenSource probes() {
        String run = UUID.randomUUID().toString();
        return actor -> "test-" + actor.name().toLowerCase(Locale.ROOT) + "-" + run;
    }

    static TokenSource keycloak() {
        record Grant(String token, Instant renew) {}
        var grants = new EnumMap<Actor, Grant>(Actor.class);
        return actor -> {
            var grant = grants.get(actor);
            if (grant == null || Instant.now().isAfter(grant.renew())) {
                String address =
                        actor.name().toLowerCase(Locale.ROOT) + (actor == Actor.GUS ? "@globex.test" : "@acme.test");
                try {
                    grant = new Grant(
                            DevKeycloak.passwordGrant("comms", address, "Local-dev-pass-1", "openid", 200)
                                    .get("access_token")
                                    .asString(),
                            Instant.now().plusSeconds(240));
                    grants.put(actor, grant);
                } catch (Exception e) {
                    throw new AssertionError("Token request failed for " + actor);
                }
            }
            return grant.token();
        };
    }
}
