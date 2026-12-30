package comms;

import static org.assertj.core.api.Assertions.assertThatIllegalStateException;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.mock.env.MockEnvironment;

class LocalProfileGuardTests {
    @Test
    void allowsLocalBareHostsUrlsAndListsOfNodes() {
        check(new MockEnvironment()
                .withProperty("spring.data.redis.host", "::1")
                .withProperty("spring.data.redis.url", "rediss://user:secret@localhost:6379/0")
                .withProperty("spring.data.redis.sentinel.nodes", "localhost:26379,127.0.0.1:26380")
                .withProperty("spring.data.redis.cluster.nodes[0]", "[::1]:6379")
                .withProperty("comms.search.uris[0]", "http://localhost:9200"));
    }

    @ParameterizedTest
    @CsvSource({
        "comms.identity.events-client.server-url, https://remote.test",
        "spring.security.oauth2.resourceserver.jwt.jwk-set-uri, https://remote.test/certs",
        "spring.mail.host, remote.test",
        "comms.ops.issuer-uri, https://remote.test/realms/comms-ops",
        "comms.ops.jwk-set-uri, https://remote.test/certs",
        "comms.search.uris, 'http://localhost:9200,https://remote.test:9200'",
        "comms.search.uris[0], https://user:secret@remote.test:9200",
        "comms.invitations.link-base, https://remote.test/invite",
        "spring.data.redis.host, remote.test",
        "spring.data.redis.host, redis://localhost",
        "spring.data.redis.url, redis://user:secret@remote.test:6379",
        "spring.data.redis.url, redis://user:bad password@localhost",
        "spring.data.redis.cluster.nodes, 'localhost:6379,remote.test:6379'",
        "spring.data.redis.sentinel.nodes[0], remote.test:26379",
        "spring.data.redis.sentinel.nodes, remote.test@localhost:26379",
        "spring.datasource.url, jdbc:postgresql://remote.test/db?password=secret"
    })
    void rejectsNonLocalSettingsWithoutLeakingTheValue(String key, String value) {
        assertThatIllegalStateException()
                .isThrownBy(() -> check(new MockEnvironment().withProperty(key, value)))
                .withMessage("Profile 'local' allows only loopback addresses for " + key.replace("[0]", ""))
                .withNoCause();
    }

    private static void check(MockEnvironment environment) {
        var guard = new LocalProfileGuard();
        guard.setEnvironment(environment);
        guard.postProcessBeanFactory(new DefaultListableBeanFactory());
    }
}
