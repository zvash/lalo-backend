package comms.architecture;

import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ClassFileImporter;
import com.tngtech.archunit.core.importer.ImportOption;
import org.junit.jupiter.api.Test;

class ArchitectureTests {

    private static final String ROOT = "comms";
    private static final JavaClasses CLASSES = new ClassFileImporter()
            .withImportOption(ImportOption.Predefined.DO_NOT_INCLUDE_TESTS)
            .importPackages(ROOT);

    @Test
    void contentUsesWorkspaceOnly() {
        ArchitectureRules.workspaceOnly(ROOT).check(CLASSES);
    }

    @Test
    void synchronousProvisioning() {
        ArchitectureRules.synchronousProvisioning(ROOT).check(CLASSES);
    }

    @Test
    void listenersDeclareStableIds() {
        ArchitectureRules.listenersDeclareStableIds(ROOT).check(CLASSES);
    }

    @Test
    void listenerIdsAreUnique() {
        ArchitectureRules.listenerIdsAreUnique().check(CLASSES);
    }

    @Test
    void moduleListenersUseTheBoundedExecutor() {
        ArchitectureRules.moduleListenersUseTheBoundedExecutor()
                .allowEmptyShould(true)
                .check(CLASSES);
    }

    @Test
    void everyPostHasOneRetryPolicy() {
        ControllerArchitectureRules.postRetryPolicies().check(CLASSES);
    }

    @Test
    void onlyIdentityAndSharedInternalsUseAccessDeniedException() {
        ArchitectureRules.accessDeniedOnlyInIdentityAndSharedInternals(ROOT).check(CLASSES);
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
    void repositoryMethodsRequireTenantId() {
        ArchitectureRules.repositoryMethodsRequireTenantId(ROOT).check(CLASSES);
    }

    @Test
    void tenantScopeExceptionsNeedAReasonAndAreForbiddenInChat() {
        ArchitectureRules.tenantScopeExceptions(ROOT).check(CLASSES);
    }

    @Test
    void moduleJdbcStaysInStorePackages() {
        ArchitectureRules.jdbcOnlyInStorePackages(ROOT).check(CLASSES);
    }

    @Test
    void modulesWithoutSchemasDoNotUseJdbc() {
        ArchitectureRules.noJdbcIn(ROOT, "realtime", "shared").check(CLASSES);
    }

    @Test
    void searchEngineStaysBehindTheSearchInterfaces() {
        ArchitectureRules.searchEngineOnlyInItsAdapter(ROOT).check(CLASSES);
    }

    @Test
    void rootWiringRespectsModuleInternals() {
        ArchitectureRules.rootCannotUseModuleInternals(ROOT).check(CLASSES);
    }

    @Test
    void modulesDoNotDependOnRootWiring() {
        ArchitectureRules.modulesCannotUseRoot(ROOT).check(CLASSES);
    }
}
