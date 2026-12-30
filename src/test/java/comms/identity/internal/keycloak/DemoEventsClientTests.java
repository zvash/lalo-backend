package comms.identity.internal.keycloak;

import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import java.time.Clock;
import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;
import tools.jackson.databind.json.JsonMapper;

class DemoEventsClientTests {
    @Test
    void cleartextServiceUrlRequiresBothProfilesAndTheExactOrigin() {
        var environment = new MockEnvironment();
        String server = "http://keycloak:8080";
        for (String profile : new String[] {"local", "demo", "prod"}) {
            environment.setActiveProfiles(profile);
            assertThatIllegalArgumentException().isThrownBy(() -> client(environment, server));
        }
        environment.setActiveProfiles("local", "demo");
        client(environment, server);
        assertThatIllegalArgumentException().isThrownBy(() -> client(environment, server + "/other"));
    }

    private static KeycloakEventsClient client(MockEnvironment environment, String server) {
        return new KeycloakEventsClient(
                new JsonMapper(), Clock.systemUTC(), environment, server, "comms-backend-events", "fixture");
    }
}
