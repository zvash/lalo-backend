package com.lalo.architecture;

import static org.assertj.core.api.Assertions.assertThat;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class RequestMappingConventionsTests {
    private static final JavaClasses APPLICATION = new ClassFileImporter()
            .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
            .importPackages("com.lalo");

    @Test
    @DisplayName("NFR-14: every application route starts with /v1/ or /ops/v1/")
    void applicationRoutesAreVersioned() {
        ControllerArchitectureRules.versionedRoutes().check(APPLICATION);
    }

    @Test
    void publicSchemaNamesAreUnique() {
        ControllerArchitectureRules.uniquePublicSchemaNames().check(APPLICATION);
    }

    @Test
    void checksEveryCombinedPathIncludingComposedMappings() {
        var fixtures = new ClassFileImporter().importPackages("fixture.arch.routes");
        var violations = ControllerArchitectureRules.versionedRoutes().evaluate(fixtures);
        assertThat(violations.getFailureReport().getDetails())
                .singleElement()
                .asString()
                .contains("/unversioned/messages");
    }

    @Test
    void catchesNestedRequestAndWrappedResponseCollisionsButIgnoresHelpersAndOperations() {
        var fixtures = new ClassFileImporter().importPackages("fixture.arch.routes");
        var violations = ControllerArchitectureRules.uniquePublicSchemaNames().evaluate(fixtures);
        assertThat(violations.getFailureReport().getDetails())
                .singleElement()
                .asString()
                .contains("ChatController$Member", "PeopleController$Member");
    }
}
