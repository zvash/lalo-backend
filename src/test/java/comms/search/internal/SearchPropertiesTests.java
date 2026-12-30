package comms.search.internal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatIllegalArgumentException;

import java.net.URI;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class SearchPropertiesTests {
    private static SearchProperties with(String uri, String username, String password) {
        return new SearchProperties(
                uri == null ? List.of() : List.of(URI.create(uri)),
                username,
                password,
                null,
                Duration.ofSeconds(1),
                Duration.ofSeconds(2),
                Duration.ofSeconds(2),
                Duration.ofSeconds(60),
                Duration.ofSeconds(5),
                500,
                new SearchProperties.Reconciliation(7, Duration.ofMinutes(10)));
    }

    @ParameterizedTest
    @ValueSource(
            strings = {"http://localhost:9200", "http://127.0.0.1:9200", "https://search.app.example", "https://a:9200/"
            })
    void accepts(String uri) {
        assertThat(with(uri, "comms-search", "secret").toString()).doesNotContain("secret", "search.app.example");
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "http://search.app.example:9200",
                "https://user:secret@search.app.example",
                "https://search.app.example/path",
                "https://search.app.example?x=secret",
                "search.app.example:9200"
            })
    void rejectsWithoutLeakingTheValue(String uri) {
        assertThatIllegalArgumentException()
                .isThrownBy(() -> with(uri, null, null))
                .withMessage("Invalid comms.search.uris");
    }

    @Test
    void demoServiceRequiresBothProfiles() {
        var settings = with("http://opensearch:9200", null, null);
        var environment = new org.springframework.mock.env.MockEnvironment();
        for (String profile : new String[] {"local", "demo", "prod"}) {
            environment.setActiveProfiles(profile);
            assertThatIllegalArgumentException()
                    .isThrownBy(() -> settings.setEnvironment(environment))
                    .withMessage("Invalid comms.search.uris");
        }
        environment.setActiveProfiles("local", "demo");
        settings.setEnvironment(environment);
    }

    @Test
    void positiveQueryTimeout() {
        var s = with("http://localhost:9200", null, null);
        assertThatIllegalArgumentException()
                .isThrownBy(() -> new SearchProperties(
                        s.uris(),
                        null,
                        null,
                        null,
                        s.connectTimeout(),
                        s.responseTimeout(),
                        Duration.ZERO,
                        s.adminTimeout(),
                        s.backoff(),
                        s.batchSize(),
                        s.reconciliation()));
    }

    @Test
    void needsAnAddressAndCompleteCredentials() {
        assertThatIllegalArgumentException().isThrownBy(() -> with(null, null, null));
        assertThatIllegalArgumentException().isThrownBy(() -> with("http://localhost:9200", "comms-search", null));
        assertThatIllegalArgumentException().isThrownBy(() -> with("http://localhost:9200", null, "secret"));
    }
}
