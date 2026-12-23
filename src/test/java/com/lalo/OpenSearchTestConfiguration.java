package com.lalo;

import fixture.search.SearchEngine;
import java.nio.file.Path;
import java.time.Duration;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.test.context.DynamicPropertyRegistrar;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;
import org.testcontainers.images.builder.ImageFromDockerfile;

/** One OpenSearch node with analysis-icu, built from the same Dockerfile as the local stack. Never reused between
 *  runs: index versions belong to the PostgreSQL container of the same context. */
@TestConfiguration(proxyBeanMethods = false)
public class OpenSearchTestConfiguration {
    private static final int PORT = 9200;

    @Bean
    GenericContainer<?> openSearch() {
        return new GenericContainer<>(new ImageFromDockerfile(TestImages.OPENSEARCH, false)
                        .withFileFromPath(".", Path.of(TestImages.OPENSEARCH_CONTEXT)))
                .withEnv("discovery.type", "single-node")
                .withEnv("DISABLE_SECURITY_PLUGIN", "true")
                .withEnv("DISABLE_INSTALL_DEMO_CONFIG", "true")
                .withEnv("OPENSEARCH_JAVA_OPTS", "-Xms512m -Xmx512m")
                .withEnv("action.auto_create_index", "-lalo-*,+*")
                // A full developer disk must not turn the indexes read-only.
                .withEnv("cluster.routing.allocation.disk.threshold_enabled", "false")
                .withExposedPorts(PORT)
                .waitingFor(Wait.forHttp("/_cluster/health?wait_for_status=yellow&timeout=1s")
                        .forStatusCode(200)
                        .withStartupTimeout(Duration.ofMinutes(3)));
    }

    @Bean
    DynamicPropertyRegistrar openSearchProperties(GenericContainer<?> openSearch) {
        return registry -> registry.add("lalo.search.uris", () -> uri(openSearch));
    }

    @Bean
    SearchEngine searchEngine(GenericContainer<?> openSearch) {
        return new SearchEngine(uri(openSearch));
    }

    private static String uri(GenericContainer<?> container) {
        return "http://127.0.0.1:" + container.getMappedPort(PORT);
    }
}
