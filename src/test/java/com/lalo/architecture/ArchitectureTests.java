package com.lalo.architecture;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import org.junit.jupiter.api.Test;

class ArchitectureTests {

    private static final String ROOT = "com.lalo";
    private static final JavaClasses CLASSES = new ClassFileImporter()
            .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
            .importPackages(ROOT);

    @Test
    void synchronousProvisioning() {
        LaloArchitectureRules.synchronousProvisioning(ROOT).check(CLASSES);
    }

    @Test
    void listenersDeclareStableIds() {
        LaloArchitectureRules.listenersDeclareStableIds(ROOT).check(CLASSES);
    }

    @Test
    void listenerIdsAreUnique() {
        LaloArchitectureRules.listenerIdsAreUnique().check(CLASSES);
    }

    @Test
    void moduleListenersUseTheBoundedExecutor() {
        LaloArchitectureRules.moduleListenersUseTheBoundedExecutor()
                .allowEmptyShould(true)
                .check(CLASSES);
    }

    @Test
    void everyPostHasOneRetryPolicy() {
        ControllerArchitectureRules.postRetryPolicies().check(CLASSES);
    }

    @Test
    void onlyIdentityAndSharedInternalsUseAccessDeniedException() {
        LaloArchitectureRules.accessDeniedOnlyInIdentityAndSharedInternals(ROOT).check(CLASSES);
    }

    @Test
    void controllersBelongInWebAndReturnDtos() {
        ControllerArchitectureRules.controllersBelongInWeb(ROOT).check(CLASSES);
        ControllerArchitectureRules.handlersReturnWebDtos(ROOT).check(CLASSES);
        ControllerArchitectureRules.dtoFieldsUseUuidForSharedIds(ROOT).check(CLASSES);
    }

    @Test
    void webDoesNotDependOnStore() {
        ControllerArchitectureRules.webCannotUseStore(ROOT).check(CLASSES);
    }

    @Test
    void repositoryMethodsRequireOrgId() {
        LaloArchitectureRules.repositoryMethodsRequireOrgId(ROOT).check(CLASSES);
    }

    @Test
    void tenantScopeExceptionsNeedAReasonAndAreForbiddenInChat() {
        LaloArchitectureRules.tenantScopeExceptions(ROOT).check(CLASSES);
    }

    @Test
    void moduleJdbcStaysInStorePackages() {
        LaloArchitectureRules.jdbcOnlyInStorePackages(ROOT).check(CLASSES);
    }

    @Test
    void modulesWithoutSchemasDoNotUseJdbc() {
        LaloArchitectureRules.noJdbcIn(ROOT, "realtime", "shared").check(CLASSES);
    }

    @Test
    void searchEngineStaysBehindTheSearchInterfaces() {
        LaloArchitectureRules.searchEngineOnlyInItsAdapter(ROOT).check(CLASSES);
    }

    @Test
    void rootWiringRespectsModuleInternals() {
        LaloArchitectureRules.rootCannotUseModuleInternals(ROOT).check(CLASSES);
    }

    @Test
    void modulesDoNotDependOnRootWiring() {
        LaloArchitectureRules.modulesCannotUseRoot(ROOT).check(CLASSES);
    }
}
