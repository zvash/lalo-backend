package com.lalo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.tngtech.archunit.core.importer.ImportOption;
import org.junit.jupiter.api.Test;
import org.springframework.modulith.core.ApplicationModules;
import org.springframework.modulith.core.Violations;

class ModuleBoundaryNegativeTests {

    @Test
    void undeclaredDependencyFailsVerification() {
        var modules = fixture(fixture.modulith.forbidden.FixtureApplication.class, "chat", "search", "shared");
        assertViolation(modules, "chat", "search");
    }

    @Test
    void accessingInternalsOfAnAllowedModuleFailsVerification() {
        var modules = fixture(fixture.modulith.internal.FixtureApplication.class, "chat", "search", "shared");
        assertViolation(modules, "search", "chat");
    }

    @Test
    void namedInterfaceDoesNotGrantAccessToTopLevelApi() {
        var modules = fixture(fixture.modulith.named.FixtureApplication.class, "chat", "realtime", "shared");
        assertThat(modules.getModuleByName("chat")
                        .orElseThrow()
                        .getNamedInterfaces()
                        .getByName("events"))
                .isPresent();
        assertViolation(modules, "realtime", "chat");
    }

    @Test
    void dependencyFromSharedFailsVerification() {
        var modules = fixture(fixture.modulith.sharedoutbound.FixtureApplication.class, "chat", "shared");
        assertViolation(modules, "shared", "chat");
    }

    @Test
    void rootAccessToModuleInternalsFailsVerification() {
        var modules = fixture(fixture.modulith.rootaccess.FixtureApplication.class, "chat");
        assertViolation(modules, "RootWiring", "chat.internal.ChatStore");
    }

    @Test
    void allowedDependenciesPassVerification() {
        fixture(fixture.modulith.valid.FixtureApplication.class, "chat", "realtime", "search", "shared")
                .verify();
    }

    private static ApplicationModules fixture(Class<?> application, String... expectedModules) {
        var modules = ApplicationModules.of(application, new ImportOption.OnlyIncludeTests());
        assertThat(modules.stream().map(module -> module.getIdentifier().toString()))
                .containsExactlyInAnyOrder(expectedModules);
        return modules;
    }

    private static void assertViolation(ApplicationModules modules, String source, String target) {
        assertThatThrownBy(modules::verify)
                .isInstanceOf(Violations.class)
                .hasMessageContaining(source)
                .hasMessageContaining(target);
    }
}
