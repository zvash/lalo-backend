package com.lalo;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.modulith.core.ApplicationModules;

class ModularityTests {

    static final ApplicationModules MODULES = ApplicationModules.of(LaloApplication.class);

    @Test
    void verifiesModularStructure() {
        MODULES.verify();
    }

    @Test
    void detectsSevenModules() {
        assertThat(MODULES.stream().map(m -> m.getIdentifier().toString()))
                .containsExactlyInAnyOrder(
                        "identity", "organizations", "chat", "search", "realtime", "notifications", "shared");
    }

    @ParameterizedTest
    @CsvSource({"identity,spi", "identity,events", "organizations,events", "chat,events"})
    void declaresNamedInterface(String module, String name) {
        assertThat(MODULES.getModuleByName(module)
                        .orElseThrow()
                        .getNamedInterfaces()
                        .getByName(name))
                .isPresent();
    }
}
