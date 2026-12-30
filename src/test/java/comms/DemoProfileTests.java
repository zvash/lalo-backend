package comms;

import static org.assertj.core.api.Assertions.assertThatIllegalStateException;

import java.io.IOException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.core.io.ClassPathResource;
import org.springframework.mock.env.MockEnvironment;

class DemoProfileTests {
    @Test
    void demoRequiresLocal() {
        assertThatIllegalStateException()
                .isThrownBy(() -> start(new MockEnvironment(), "demo"))
                .withMessage("Profile 'demo' requires 'local'.");
    }

    @ParameterizedTest
    @CsvSource({
        "spring.datasource.url,jdbc:postgresql://postgres:5432/comms",
        "spring.flyway.url,jdbc:postgresql://postgres:5432/comms",
        "spring.data.redis.host,valkey",
        "spring.mail.host,mailpit",
        "comms.search.uris,http://opensearch:9200",
        "comms.identity.events-client.server-url,http://keycloak:8080",
        "comms.identity.admin-client.server-url,http://keycloak:8080",
        "comms.ops.jwk-set-uri,http://keycloak:8080",
        "spring.security.oauth2.resourceserver.jwt.jwk-set-uri,http://keycloak:8080"
    })
    void localWithoutDemoRejectsServiceNames(String key, String value) {
        assertThatIllegalStateException()
                .isThrownBy(() -> start(new MockEnvironment().withProperty(key, value), "local"))
                .withMessageContaining(key);
    }

    @Test
    void combinedProfilesAcceptTheDemoSettings() throws IOException {
        var environment = new MockEnvironment();
        for (String profile : new String[] {"local", "demo"}) {
            var resource = new ClassPathResource("application-" + profile + ".yaml");
            new YamlPropertySourceLoader().load(profile, resource).forEach(environment.getPropertySources()::addFirst);
        }
        start(environment, "local", "demo");
    }

    @ParameterizedTest
    @CsvSource({
        "spring.mail.host,postgres",
        "comms.ops.issuer-uri,http://keycloak:8080",
        "comms.invitations.link-base,http://web:8080",
        "comms.search.uris,http://opensearch.example"
    })
    void demoKeepsTheAllowlistSpecificToEachSetting(String key, String value) {
        assertThatIllegalStateException()
                .isThrownBy(() -> start(new MockEnvironment().withProperty(key, value), "local", "demo"))
                .withMessageContaining(key);
    }

    private static void start(MockEnvironment environment, String... profiles) {
        try (var context = new AnnotationConfigApplicationContext()) {
            environment.setActiveProfiles(profiles);
            context.setEnvironment(environment);
            context.register(LocalProfileGuard.class);
            context.refresh();
        }
    }
}
