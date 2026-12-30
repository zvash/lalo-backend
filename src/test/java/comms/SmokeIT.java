package comms;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.test.annotation.DirtiesContext;
import smoke.SmokeChecks;

@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
            "comms.search.indexing.enabled=true",
            "comms.api.problem-type-base=https://docs.app.example/errors/",
            "comms.events.resubmission.cron=-"
        })
@Import({
    OpenSearchTestConfiguration.class,
    IsolatedPostgresTestConfiguration.class,
    IsolatedValkeyTestConfiguration.class,
    SmokeStack.class
})
@DirtiesContext
class SmokeIT {
    @ParameterizedTest(name = "{index} {0}")
    @ValueSource(strings = {"password:comms-dev-cli", "pkce:comms-web:http://127.0.0.1:3000/callback"})
    @DisplayName(
            "F1 F2 F3 F4 F5 F6 F7 CHT-05 CHT-11 ID-01 ID-02 ID-03 ID-05 USR-01 ORG-01 ORG-03 ORG-05 ORG-06 with fresh accounts")
    void smoke(String tokens, @LocalServerPort int port, @Autowired SmokeStack.Services services) {
        try (var checks = new SmokeChecks(services.target(port, tokens), System.out::println)) {
            checks.run();
        }
    }
}
