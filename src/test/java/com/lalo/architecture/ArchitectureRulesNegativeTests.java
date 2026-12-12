package com.lalo.architecture;

import static org.assertj.core.api.Assertions.assertThat;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.lang.ArchRule;
import org.junit.jupiter.api.Test;

class ArchitectureRulesNegativeTests {

    private static final String GOOD = "fixture.arch.good";
    private static final String BAD = "fixture.arch.bad";
    private static final JavaClasses BAD_CLASSES = new ClassFileImporter().importPackages(BAD);

    @Test
    void validStoreAndRootWiringPass() {
        var classes = new ClassFileImporter().importPackages(GOOD);
        LaloArchitectureRules.jdbcOnlyInStorePackages(GOOD).check(classes);
        LaloArchitectureRules.noJdbcIn(GOOD, "realtime", "shared").check(classes);
        LaloArchitectureRules.repositoryMethodsRequireOrgId(GOOD).check(classes);
        LaloArchitectureRules.tenantScopeExceptions(GOOD).check(classes);
        LaloArchitectureRules.rootCannotUseModuleInternals(GOOD).check(classes);
        LaloArchitectureRules.modulesCannotUseRoot(GOOD).check(classes);
    }

    @Test
    void rejectsUnscopedRepositoryAndJdbcStoreMethods() {
        var violations = LaloArchitectureRules.repositoryMethodsRequireOrgId(BAD)
                .evaluate(BAD_CLASSES)
                .getFailureReport()
                .getDetails();
        assertThat(violations)
                .satisfiesExactlyInAnyOrder(
                        v -> assertThat(v).contains("MessageRepository.findAll(java.util.UUID)"),
                        v -> assertThat(v).contains("MessageRepository.insert("),
                        v -> assertThat(v).contains("ConnectionStore.findAll()"));
    }

    @Test
    void rejectsChatOptOutsAndBlankReasons() {
        var violations = LaloArchitectureRules.tenantScopeExceptions(BAD)
                .evaluate(BAD_CLASSES)
                .getFailureReport()
                .getDetails();
        assertThat(violations)
                .satisfiesExactlyInAnyOrder(
                        v -> assertThat(v).contains("ConversationRepository", "cannot use @NotTenantScoped in Chat"),
                        v -> assertThat(v)
                                .contains("MessageRepository.readAll()", "cannot use @NotTenantScoped in Chat"),
                        v -> assertThat(v)
                                .contains("MembershipRepository.readAll()", "non-blank @NotTenantScoped reason"));
    }

    @Test
    void rejectsJdbcInWebAndInASchemalessStore() {
        assertOnlyViolation(LaloArchitectureRules.jdbcOnlyInStorePackages(BAD), "MessageController", "JdbcClient");
        assertOnlyViolation(LaloArchitectureRules.noJdbcIn(BAD, "realtime", "shared"), "ConnectionStore", "DataSource");
    }

    @Test
    void rejectsRootAccessToModuleInternals() {
        assertOnlyViolation(LaloArchitectureRules.rootCannotUseModuleInternals(BAD), "RootWiring", "MessageController");
    }

    @Test
    void rejectsModuleAccessToRootWiring() {
        assertOnlyViolation(LaloArchitectureRules.modulesCannotUseRoot(BAD), "MessageController", "RootWiring");
    }

    private static void assertOnlyViolation(ArchRule rule, String origin, String target) {
        assertThat(rule.evaluate(BAD_CLASSES).getFailureReport().getDetails())
                .as(rule.getDescription())
                .singleElement()
                .asString()
                .contains(origin, target);
    }
}
