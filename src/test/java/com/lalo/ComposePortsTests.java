package com.lalo;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.yaml.snakeyaml.Yaml;

class ComposePortsTests {
    @Test
    void allPublishedPortsUseLoopback() throws IOException {
        assertThat(unsafeServices(Files.readString(Path.of("compose.yaml")))).isEmpty();
    }

    @Test
    void detectsUnsafePortsEvenAfterASafePort() {
        assertThat(unsafeServices("""
                services:
                  example:
                    ports: ["127.0.0.1:8000:80", "8001:81", "0.0.0.0:8002:82"]
                """)).containsExactly("example", "example");
    }

    private static List<String> unsafeServices(String compose) {
        Map<String, Map<String, Map<String, Object>>> document = new Yaml().load(compose);
        var unsafe = new ArrayList<String>();
        document.get("services").forEach((name, service) -> {
            for (Object port : (List<?>) service.getOrDefault("ports", List.of())) {
                boolean local = port instanceof Map<?, ?> mapping
                        ? "127.0.0.1".equals(mapping.get("host_ip"))
                        : port.toString().startsWith("127.0.0.1:");
                if (!local) {
                    unsafe.add(name);
                }
            }
        });
        return unsafe;
    }
}
