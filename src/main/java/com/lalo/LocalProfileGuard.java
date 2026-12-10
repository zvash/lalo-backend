package com.lalo;

import java.net.URI;
import java.util.List;
import java.util.Set;

import org.springframework.beans.factory.config.BeanFactoryPostProcessor;
import org.springframework.beans.factory.config.ConfigurableListableBeanFactory;
import org.springframework.context.EnvironmentAware;
import org.springframework.context.annotation.Profile;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

/** TRD 14.13: profile "local" talks only to services on this computer. */
@Component
@Profile("local")
class LocalProfileGuard implements BeanFactoryPostProcessor, EnvironmentAware {

    private static final Set<String> LOCAL_HOSTS = Set.of("localhost", "127.0.0.1", "[::1]");

    private static final List<String> KEYS = List.of(
            "spring.datasource.url",
            "spring.flyway.url",
            "spring.security.oauth2.resourceserver.jwt.issuer-uri",
            "lalo.identity.admin-client.server-url",
            "lalo.ops.issuer-uri",
            "lalo.search.uris");

    private Environment environment;

    @Override
    public void setEnvironment(Environment environment) {
        this.environment = environment;
    }

    @Override
    public void postProcessBeanFactory(ConfigurableListableBeanFactory beanFactory) {
        for (String key : KEYS) {
            String value = environment.getProperty(key);
            if (value == null || value.isBlank()) {
                continue;
            }
            for (String uri : value.split(",")) {
                String host = URI.create(uri.trim().replaceFirst("^jdbc:", "")).getHost();
                if (!LOCAL_HOSTS.contains(host)) {
                    throw new IllegalStateException(
                            "Profile 'local' allows only localhost, but " + key + " = " + uri);
                }
            }
        }
    }
}