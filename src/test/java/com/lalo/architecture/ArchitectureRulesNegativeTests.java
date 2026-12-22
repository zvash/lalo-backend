package com.lalo.architecture;

import static org.assertj.core.api.Assertions.assertThat;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.lang.ArchRule;
import fixture.events.ProbeListener;
import java.lang.reflect.Method;
import java.util.ArrayList;
import org.junit.jupiter.api.Test;
import org.springframework.modulith.events.ApplicationModuleListener;

class ArchitectureRulesNegativeTests {

    private static final String GOOD = "fixture.arch.good";
    private static final String BAD = "fixture.arch.bad";
    private static final JavaClasses BAD_CLASSES = new ClassFileImporter().importPackages(BAD);

    static class UnqualifiedListener {
        @ApplicationModuleListener(id = "fixture.unqualified")
        void handle(String event) {}
    }

    @Test
    void synchronousProvisioning() {
        assertThat(LaloArchitectureRules.synchronousProvisioning(BAD)
                        .evaluate(BAD_CLASSES)
                        .getFailureReport()
                        .toString())
                .contains(
                        "SyncListener.second",
                        "SyncListener.other",
                        "DuplicateProvisioning.asynchronous",
                        "DuplicateProvisioning.afterCommit",
                        "found 2");
    }

    @Test
    void rejectsMissingMalformedAndForeignListenerIds() {
        LaloArchitectureRules.listenersDeclareStableIds(GOOD).check(new ClassFileImporter().importPackages(GOOD));
        assertThat(LaloArchitectureRules.listenersDeclareStableIds(BAD)
                        .evaluate(BAD_CLASSES)
                        .getFailureReport()
                        .getDetails())
                .hasSize(3)
                .anySatisfy(line -> assertThat(line).contains("UnnamedListener.missing", "search.<purpose>"))
                .anySatisfy(line -> assertThat(line).contains("UnnamedListener.malformed", "search.<purpose>"))
                .anySatisfy(line -> assertThat(line).contains("UnnamedListener.foreign", "search.<purpose>"));
    }

    @Test
    void rejectsDuplicateListenerIdsAcrossClasses() {
        var rule = LaloArchitectureRules.listenerIdsAreUnique();
        rule.check(new ClassFileImporter().importPackages(GOOD));
        assertThat(rule.evaluate(BAD_CLASSES).getFailureReport().getDetails())
                .singleElement()
                .asString()
                .contains("search.index-message", "FirstListener.index", "SecondListener.index");
    }

    @Test
    void rejectsListenersThatUseTheDefaultExecutor() {
        var rule = LaloArchitectureRules.moduleListenersUseTheBoundedExecutor();
        rule.check(new ClassFileImporter().importClasses(ProbeListener.class));
        assertThat(rule.evaluate(new ClassFileImporter().importClasses(UnqualifiedListener.class))
                        .getFailureReport()
                        .getDetails())
                .singleElement()
                .asString()
                .contains("UnqualifiedListener.handle", "listenerExecutor");
    }

    @Test
    void checksComposedAndUnrestrictedPostMappingsAndOptOutReasons() {
        var rule = ControllerArchitectureRules.postRetryPolicies();
        rule.check(new ClassFileImporter().importPackages(GOOD));
        assertThat(rule.evaluate(BAD_CLASSES).getFailureReport().getDetails())
                .satisfiesExactlyInAnyOrder(
                        v -> assertThat(v).contains("MessageController.row()", "exactly one"),
                        v -> assertThat(v).contains("RetryController.missing()", "exactly one"),
                        v -> assertThat(v).contains("RetryController.both()", "exactly one"),
                        v -> assertThat(v).contains("RetryController.blank()", "non-blank"));
    }

    @Test
    void rejectsTheSearchClientOutsideItsAdapter() {
        assertOnlyViolation(
                LaloArchitectureRules.searchEngineOnlyInItsAdapter(BAD), "EngineUser.client", "OpenSearchClient");
    }

    @Test
    void rejectsAccessDeniedExceptionInChat() {
        assertOnlyViolation(
                LaloArchitectureRules.accessDeniedOnlyInIdentityAndSharedInternals(BAD),
                "ConversationService",
                "AccessDeniedException");
    }

    @Test
    void acceptsWebDtosAndSupportedWrappers() {
        var classes = new ClassFileImporter().importPackages(GOOD);
        ControllerArchitectureRules.handlersReturnWebDtos(GOOD).check(classes);
        ControllerArchitectureRules.controllersBelongInWeb(GOOD).check(classes);
        ControllerArchitectureRules.webCannotUseStore(GOOD).check(classes);
        ControllerArchitectureRules.dtoFieldsUseUuidForSharedIds(GOOD).check(classes);
    }

    @Test
    void rejectsStoreRowsAndUnsupportedResponseTypes() {
        var violations = ControllerArchitectureRules.handlersReturnWebDtos(BAD).evaluate(BAD_CLASSES);
        var methodNames = new ArrayList<String>();
        violations.handleViolations(
                (methods, message) -> methods.forEach(method -> methodNames.add(method.getName())), new Method[0]);
        assertThat(methodNames)
                .containsExactlyInAnyOrder(
                        "row", "wrappedRow", "object", "optional", "map", "wildcard", "raw", "string");
    }

    @Test
    void rejectsControllersOutsideWebAndSharedIdsInDtoFields() {
        assertOnlyViolation(
                ControllerArchitectureRules.controllersBelongInWeb(BAD), "MisplacedController", "internal.web");
        assertOnlyViolation(
                ControllerArchitectureRules.dtoFieldsUseUuidForSharedIds(BAD), "MemberResponse.ids", "UserId");
    }

    @Test
    void rejectsWebDependenciesOnStore() {
        var violations = ControllerArchitectureRules.webCannotUseStore(BAD)
                .evaluate(BAD_CLASSES)
                .getFailureReport()
                .getDetails();
        assertThat(violations)
                .satisfiesExactlyInAnyOrder(
                        v -> assertThat(v).contains("MessageController.row()", "MessageRow"),
                        v -> assertThat(v).contains("MessageController.wrappedRow()", "MessageRow"));
    }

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
