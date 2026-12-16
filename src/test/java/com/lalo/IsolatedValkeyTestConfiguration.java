package com.lalo;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.testcontainers.containers.GenericContainer;

@TestConfiguration(proxyBeanMethods = false)
public class IsolatedValkeyTestConfiguration {

    @Bean
    @ServiceConnection(name = "redis")
    GenericContainer<?> valkey() throws java.io.IOException {
        // Docker can reassign an ephemeral published port on stop/start. Keep this instance reachable.
        try (var free = new java.net.ServerSocket(0)) {
            var container = new GenericContainer<>(TestImages.VALKEY).withExposedPorts(6379);
            container.setPortBindings(java.util.List.of("127.0.0.1:" + free.getLocalPort() + ":6379"));
            return container;
        }
    }
}
