package com.lalo.architecture;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import com.tngtech.archunit.lang.ArchRule;
import java.util.Arrays;

final class LaloArchitectureRules {

    private static final String[] JDBC_PACKAGES = {"org.springframework.jdbc..", "javax.sql..", "java.sql.."};

    private LaloArchitectureRules() {}

    static ArchRule jdbcOnlyInStorePackages(String root) {
        return noClasses()
                .that()
                .resideInAPackage(root + ".(*)..")
                .and()
                .resideOutsideOfPackage(root + ".(*).internal.store..")
                .should()
                .dependOnClassesThat()
                .resideInAnyPackage(JDBC_PACKAGES)
                .allowEmptyShould(true);
    }

    static ArchRule noJdbcIn(String root, String... modules) {
        String[] packages =
                Arrays.stream(modules).map(module -> root + "." + module + "..").toArray(String[]::new);
        return noClasses()
                .that()
                .resideInAnyPackage(packages)
                .should()
                .dependOnClassesThat()
                .resideInAnyPackage(JDBC_PACKAGES)
                .allowEmptyShould(true);
    }

    static ArchRule rootCannotUseModuleInternals(String root) {
        return noClasses()
                .that()
                .resideInAPackage(root)
                .should()
                .dependOnClassesThat()
                .resideInAPackage(root + ".(*).internal..");
    }

    static ArchRule modulesCannotUseRoot(String root) {
        return noClasses()
                .that()
                .resideInAPackage(root + ".(*)..")
                .should()
                .dependOnClassesThat()
                .resideInAPackage(root)
                .allowEmptyShould(true);
    }
}
