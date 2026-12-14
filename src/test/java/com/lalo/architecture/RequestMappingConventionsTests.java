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
    @DisplayName("ID-10: every endpoint under /v1/orgs/{orgId} has @RequiresPermission")
    void organizationPermissions() {
        ControllerArchitectureRules.organizationRoutesRequirePermission().check(APPLICATION);
    }

    @Test
    void detectsMissingRenamedMisplacedAndComposedMappings() {
        var fixtures = new ClassFileImporter().importPackages("fixture.arch.permissions");
        var details = ControllerArchitectureRules.organizationRoutesRequirePermission()
                .evaluate(fixtures)
                .getFailureReport()
                .getDetails();
        assertThat(details)
                .extracting(line -> line.substring(line.indexOf("/v1")))
                .containsExactlyInAnyOrder(
                        "/v1/orgs/{orgId} has no @RequiresPermission",
                        "/v1/orgs/{id}/users must name the organization variable orgId",
                        "/v1/me/details has @RequiresPermission but no {orgId}",
                        "/v1/orgs/{orgId}/composed has no @RequiresPermission",
                        "/v1/orgs/{orgId}/custom has no @RequiresPermission");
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
