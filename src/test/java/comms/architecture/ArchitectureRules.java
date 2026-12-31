package comms.architecture;

import static com.tngtech.archunit.base.DescribedPredicate.describe;
import static com.tngtech.archunit.core.domain.JavaClass.Predicates.resideInAPackage;
import static com.tngtech.archunit.core.domain.JavaClass.Predicates.resideInAnyPackage;
import static com.tngtech.archunit.core.domain.JavaClass.Predicates.simpleNameEndingWith;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.methods;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaMethod;
import com.tngtech.archunit.core.domain.properties.HasAnnotations;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ArchRule;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.SimpleConditionEvent;
import comms.identity.events.AccountProvisioned;
import comms.shared.NotTenantScoped;
import comms.shared.OrgId;
import comms.shared.WorkspaceId;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.regex.Pattern;
import org.springframework.context.event.EventListener;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.scheduling.annotation.Async;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.transaction.event.TransactionalEventListener;

final class ArchitectureRules {

    private static final String[] JDBC_PACKAGES = {"org.springframework.jdbc..", "javax.sql..", "java.sql.."};

    private ArchitectureRules() {}

    static ArchRule synchronousProvisioning(String root) {
        return methods()
                .that()
                .areMetaAnnotatedWith(EventListener.class)
                .should(
                        new ArchCondition<>(
                                "create one profile synchronously and handle other module events asynchronously") {
                            private int handlers;

                            @Override
                            public void init(Collection<JavaMethod> methods) {
                                handlers = 0;
                            }

                            @Override
                            public void check(JavaMethod method, ConditionEvents events) {
                                var target = method.reflect();
                                var listener = AnnotatedElementUtils.findMergedAnnotation(target, EventListener.class);
                                var types = listener.classes().length == 0
                                        ? target.getParameterTypes()
                                        : listener.classes();
                                for (var type : types) {
                                    if (type == AccountProvisioned.class) {
                                        if (!method.getOwner().getPackageName().startsWith(root + ".organizations.")
                                                || AnnotatedElementUtils.hasAnnotation(target, Async.class)
                                                || AnnotatedElementUtils.hasAnnotation(
                                                        target.getDeclaringClass(), Async.class)
                                                || AnnotatedElementUtils.hasAnnotation(
                                                        target, TransactionalEventListener.class)) {
                                            events.add(SimpleConditionEvent.violated(
                                                    method,
                                                    method.getFullName() + " must run synchronously in Organizations"));
                                        } else handlers++;
                                    } else if (type.getPackageName().startsWith(root + ".")
                                            && type.getPackageName().contains(".events")
                                            && !method.isAnnotatedWith(ApplicationModuleListener.class)) {
                                        events.add(SimpleConditionEvent.violated(
                                                method, method.getFullName() + " must use @ApplicationModuleListener"));
                                    }
                                }
                            }

                            @Override
                            public void finish(ConditionEvents events) {
                                if (handlers != 1)
                                    events.add(SimpleConditionEvent.violated(
                                            this,
                                            "Expected one synchronous AccountProvisioned handler, found " + handlers));
                            }
                        });
    }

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

    static ArchRule workspaceOnly(String root) {
        return classes()
                .that()
                .resideInAnyPackage(root + ".chat..", root + ".search..", root + ".realtime..")
                .should(new ArchCondition<>("use only workspace tenant keys") {
                    @Override
                    public void check(JavaClass type, ConditionEvents events) {
                        if (type.getDirectDependenciesFromSelf().stream()
                                .anyMatch(dep -> dep.getTargetClass().isEquivalentTo(OrgId.class))) {
                            events.add(SimpleConditionEvent.violated(type, type.getName() + " depends on OrgId"));
                        }
                        // ArchUnit dependencies do not expose SQL literals. Include constants used in concatenations
                        // too.
                        try (var bytes =
                                type.getSource().orElseThrow().getUri().toURL().openStream()) {
                            for (var entry : java.lang.classfile.ClassFile.of()
                                    .parse(bytes.readAllBytes())
                                    .constantPool()) {
                                if (entry instanceof java.lang.classfile.constantpool.Utf8Entry text
                                        && text.stringValue()
                                                .toLowerCase(java.util.Locale.ROOT)
                                                .contains("org_id")) {
                                    events.add(
                                            SimpleConditionEvent.violated(type, type.getName() + " contains org_id"));
                                    break;
                                }
                            }
                        } catch (java.io.IOException failure) {
                            throw new java.io.UncheckedIOException(failure);
                        }
                    }
                });
    }

    static ArchRule repositoryMethodsRequireTenantId(String root) {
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
                .should(new ArchCondition<>("take an OrgId or WorkspaceId directly or as a record component") {
                    @Override
                    public void check(JavaMethod method, ConditionEvents events) {
                        if (method.getRawParameterTypes().stream().noneMatch(ArchitectureRules::carriesTenantId)) {
                            events.add(SimpleConditionEvent.violated(
                                    method, method.getFullName() + " has no tenant ID parameter"));
                        }
                    }
                })
                .allowEmptyShould(true);
    }

    private static boolean carriesTenantId(JavaClass type) {
        return type.isEquivalentTo(WorkspaceId.class)
                || type.isEquivalentTo(OrgId.class)
                || (type.isRecord()
                        && Arrays.stream(type.reflect().getRecordComponents())
                                .anyMatch(component -> component.getType() == OrgId.class
                                        || component.getType() == WorkspaceId.class));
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

    /** ADR-008, TC-07: the search engine stays replaceable. */
    static ArchRule searchEngineOnlyInItsAdapter(String root) {
        return noClasses()
                .that()
                .resideOutsideOfPackage(root + ".search.internal.opensearch..")
                .should()
                .dependOnClassesThat()
                .resideInAnyPackage("org.opensearch..", "org.apache.hc..")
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
