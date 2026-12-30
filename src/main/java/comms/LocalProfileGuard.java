package comms;

import java.net.URI;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import org.springframework.beans.factory.config.BeanFactoryPostProcessor;
import org.springframework.beans.factory.config.ConfigurableListableBeanFactory;
import org.springframework.boot.context.properties.bind.Bindable;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.context.EnvironmentAware;
import org.springframework.context.annotation.Profile;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

/** TRD 14.13: profile "local" talks only to services on this computer. */
@Component
@Profile({"local", "demo"})
class LocalProfileGuard implements BeanFactoryPostProcessor, EnvironmentAware {

    private static final Set<String> LOCAL_HOSTS = Set.of("localhost", "127.0.0.1", "[::1]", "::1");

    private static final List<String> KEYS = List.of(
            "comms.invitations.link-base",
            "spring.datasource.url",
            "spring.flyway.url",
            "spring.security.oauth2.resourceserver.jwt.issuer-uri",
            "spring.security.oauth2.resourceserver.jwt.jwk-set-uri",
            "comms.identity.admin-client.server-url",
            "comms.identity.events-client.server-url",
            "comms.ops.issuer-uri",
            "comms.ops.jwk-set-uri",
            "spring.data.redis.url");

    private Environment environment;

    @Override
    public void setEnvironment(Environment environment) {
        this.environment = environment;
    }

    @Override
    public void postProcessBeanFactory(ConfigurableListableBeanFactory beanFactory) {
        if (environment.matchesProfiles("demo") && !environment.matchesProfiles("local")) {
            throw new IllegalStateException("Profile 'demo' requires 'local'.");
        }
        for (String key : KEYS) {
            String value = environment.getProperty(key);
            if (value == null || value.isBlank()) {
                continue;
            }
            for (String uri : value.split(",")) {
                requireLocal(key, uriHost(key, uri.trim().replaceFirst("^jdbc:", "")));
            }
        }
        var binder = Binder.get(environment);
        // Bind the list: a YAML list has indexed keys, which getProperty does not return.
        for (String uri :
                binder.bind("comms.search.uris", Bindable.listOf(String.class)).orElse(List.of())) {
            requireLocal("comms.search.uris", uriHost("comms.search.uris", uri.trim()));
        }
        requireLocal("spring.mail.host", environment.getProperty("spring.mail.host", "localhost"));
        var hostKey = "spring.data.redis.host";
        requireLocal(hostKey, environment.getProperty(hostKey, "localhost"));

        for (String key : List.of("spring.data.redis.sentinel.nodes", "spring.data.redis.cluster.nodes")) {
            for (String node : binder.bind(key, Bindable.listOf(String.class)).orElse(List.of())) {
                // Node settings are host:port pairs. Do not treat credentials or paths as part of a URI.
                int separator = node.lastIndexOf(':');
                if (separator <= 0 || !node.substring(separator + 1).matches("[0-9]+")) {
                    throw invalid(key);
                }
                requireLocal(key, node.substring(0, separator));
            }
        }
    }

    private static String uriHost(String key, String value) {
        try {
            return URI.create(value).getHost();
        } catch (IllegalArgumentException malformed) {
            throw invalid(key);
        }
    }

    private void requireLocal(String key, String host) {
        if (host != null && LOCAL_HOSTS.contains(host.toLowerCase(Locale.ROOT))) {
            return;
        }
        String service =
                switch (key) {
                    case "spring.datasource.url", "spring.flyway.url" -> "postgres";
                    case "spring.data.redis.host" -> "valkey";
                    case "spring.mail.host" -> "mailpit";
                    case "comms.search.uris" -> "opensearch";
                    case "spring.security.oauth2.resourceserver.jwt.jwk-set-uri",
                            "comms.ops.jwk-set-uri",
                            "comms.identity.admin-client.server-url",
                            "comms.identity.events-client.server-url" -> "keycloak";
                    default -> null;
                };
        if (!environment.matchesProfiles("demo") || service == null || !service.equals(host)) {
            throw invalid(key);
        }
    }

    private static IllegalStateException invalid(String key) {
        return new IllegalStateException("Profile 'local' allows only loopback addresses for " + key);
    }
}
