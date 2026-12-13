package com.lalo.architecture;

import static com.tngtech.archunit.base.DescribedPredicate.describe;
import static com.tngtech.archunit.core.domain.JavaClass.Predicates.resideInAPackage;
import static com.tngtech.archunit.core.domain.JavaClass.Predicates.resideInAnyPackage;
import static com.tngtech.archunit.core.domain.JavaClass.Predicates.simpleNameEndingWith;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.methods;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import com.lalo.shared.NotTenantScoped;
import com.lalo.shared.OrgId;
import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaMethod;
import com.tngtech.archunit.core.domain.properties.HasAnnotations;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ArchRule;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.SimpleConditionEvent;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.regex.Pattern;
import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.scheduling.annotation.Async;
import org.springframework.security.access.AccessDeniedException;

final class LaloArchitectureRules {

    private static final String[] JDBC_PACKAGES = {"org.springframework.jdbc..", "javax.sql..", "java.sql.."};

    private LaloArchitectureRules() {}

    static ArchRule listenersDeclareStableIds(String root) {
        return methods()
                .that()
                .areDeclaredInClassesThat()
                .resideInAPackage(root + "..")
                .and()
                .areAnnotatedWith(ApplicationModuleListener.class)
                .should(new ArchCondition<>("declare an ID starting with the owning module") {
                    @Override
                    public void check(JavaMethod method, ConditionEvents events) {
                        var id = method.getAnnotationOfType(ApplicationModuleListener.class)
                                .id();
                        var owner = method.getOwner().getPackageName();
                        var module = owner.equals(root)
                                ? ""
                                : owner.substring(root.length() + 1).split("\\.")[0];
                        if (module.isEmpty() || !id.matches(Pattern.quote(module) + "\\.[a-z0-9-]+(\\.[a-z0-9-]+)*")) {
                            events.add(SimpleConditionEvent.violated(
                                    method,
                                    method.getFullName() + " needs a listener ID of the form "
                                            + (module.isEmpty() ? "<module>" : module) + ".<purpose>"));
                        }
                    }
                })
                .allowEmptyShould(true);
    }

    static ArchRule listenerIdsAreUnique() {
        return methods()
                .that()
                .areAnnotatedWith(ApplicationModuleListener.class)
                .should(new ArchCondition<>("declare globally unique listener IDs") {
                    private final HashMap<String, JavaMethod> owners = new HashMap<>();

                    @Override
                    public void init(Collection<JavaMethod> methods) {
                        owners.clear();
                    }

                    @Override
                    public void check(JavaMethod method, ConditionEvents events) {
                        var id = method.getAnnotationOfType(ApplicationModuleListener.class)
                                .id();
                        var previous = owners.putIfAbsent(id, method);
                        if (previous != null) {
                            events.add(SimpleConditionEvent.violated(
                                    method,
                                    method.getFullName() + " shares listener ID " + id + " with "
                                            + previous.getFullName()));
                        }
                    }
                })
                .allowEmptyShould(true);
    }

    static ArchRule moduleListenersUseTheBoundedExecutor() {
        return methods()
                .that()
                .areAnnotatedWith(ApplicationModuleListener.class)
                .should()
                .haveRawReturnType(void.class)
                .andShould()
                .beAnnotatedWith(describe(
                        "@Async(\"listenerExecutor\")",
                        annotation -> annotation.getRawType().isEquivalentTo(Async.class)
                                && annotation.as(Async.class).value().equals("listenerExecutor")));
    }

    static ArchRule accessDeniedOnlyInIdentityAndSharedInternals(String root) {
        return noClasses()
                .that()
                .resideInAPackage(root + "..")
                .and()
                .resideOutsideOfPackages(root + ".identity..", root + ".shared.internal..")
                .should()
                .dependOnClassesThat()
                .areAssignableTo(AccessDeniedException.class);
    }

    static ArchRule repositoryMethodsRequireOrgId(String root) {
        var jdbcPackage = resideInAnyPackage(JDBC_PACKAGES);
        DescribedPredicate<JavaClass> usesJdbc =
                describe("use JDBC", type -> type.getDirectDependenciesFromSelf().stream()
                        .anyMatch(dependency -> jdbcPackage.test(dependency.getTargetClass())));
        var repositories = resideInAPackage(root + ".(*).internal.store..")
                .and(simpleNameEndingWith("Repository").or(usesJdbc));
        return methods()
                .that()
                .areDeclaredInClassesThat(repositories)
                .and()
                .areNotPrivate()
                .and()
                .areNotStatic()
                .and()
                .areNotAnnotatedWith(NotTenantScoped.class)
                .and()
                .areDeclaredInClassesThat()
                .areNotAnnotatedWith(NotTenantScoped.class)
                .should(new ArchCondition<>("take an OrgId directly or as a record component") {
                    @Override
                    public void check(JavaMethod method, ConditionEvents events) {
                        if (method.getRawParameterTypes().stream().noneMatch(LaloArchitectureRules::carriesOrgId)) {
                            events.add(SimpleConditionEvent.violated(
                                    method, method.getFullName() + " has no OrgId parameter"));
                        }
                    }
                })
                .allowEmptyShould(true);
    }

    private static boolean carriesOrgId(JavaClass type) {
        return type.isEquivalentTo(OrgId.class)
                || (type.isRecord()
                        && Arrays.stream(type.reflect().getRecordComponents())
                                .anyMatch(component -> component.getType() == OrgId.class));
    }

    static ArchRule tenantScopeExceptions(String root) {
        var chatPackage = resideInAPackage(root + ".chat..");
        return classes()
                .that()
                .resideInAPackage(root + "..")
                .should(new ArchCondition<>("use @NotTenantScoped only outside Chat and with a reason") {
                    @Override
                    public void check(JavaClass type, ConditionEvents events) {
                        boolean inChat = chatPackage.test(type);
                        checkTenantScopeException(type, inChat, events);
                        type.getMethods().forEach(method -> checkTenantScopeException(method, inChat, events));
                    }
                });
    }

    private static void checkTenantScopeException(HasAnnotations<?> element, boolean inChat, ConditionEvents events) {
        element.tryGetAnnotationOfType(NotTenantScoped.class).ifPresent(annotation -> {
            if (inChat) {
                events.add(SimpleConditionEvent.violated(
                        element, element.getDescription() + " cannot use @NotTenantScoped in Chat"));
            } else if (annotation.reason().isBlank()) {
                events.add(SimpleConditionEvent.violated(
                        element, element.getDescription() + " needs a non-blank @NotTenantScoped reason"));
            }
        });
    }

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
