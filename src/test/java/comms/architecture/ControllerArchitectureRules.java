package comms.architecture;

import static com.tngtech.archunit.base.DescribedPredicate.describe;
import static com.tngtech.archunit.core.domain.JavaClass.Predicates.RECORDS;
import static com.tngtech.archunit.core.domain.JavaClass.Predicates.resideInAPackage;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.fields;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaField;
import com.tngtech.archunit.core.domain.PackageMatcher;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ArchRule;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.SimpleConditionEvent;
import comms.identity.RequiresOrg;
import comms.identity.RequiresWorkspace;
import comms.identity.internal.access.TenantRoute;
import comms.shared.ConversationId;
import comms.shared.CursorPage;
import comms.shared.Idempotent;
import comms.shared.NotIdempotent;
import comms.shared.OrgId;
import comms.shared.UserId;
import comms.shared.WorkspaceId;
import java.lang.reflect.Method;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.springframework.core.GenericTypeResolver;
import org.springframework.core.MethodIntrospector;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.util.ReflectionUtils.MethodFilter;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

final class ControllerArchitectureRules {

    private static final DescribedPredicate<JavaClass> CONTROLLERS = describe(
            "are Spring MVC controllers",
            type -> !type.isAnnotation() && AnnotatedElementUtils.hasAnnotation(type.reflect(), Controller.class));
    private static final Set<Class<?>> WRAPPERS = Set.of(ResponseEntity.class, List.class, CursorPage.class);
    private static final Set<String> SHARED_IDS = Set.of(
            WorkspaceId.class.getName(), OrgId.class.getName(), UserId.class.getName(), ConversationId.class.getName());
    private static final MethodFilter REQUEST_MAPPINGS =
            method -> AnnotatedElementUtils.hasAnnotation(method, RequestMapping.class);

    private ControllerArchitectureRules() {}

    // Let Spring combine class and method paths, including composed mapping annotations.
    private static final class Mappings extends RequestMappingHandlerMapping {
        Map<Method, RequestMappingInfo> forController(Class<?> controller) {
            return MethodIntrospector.selectMethods(controller, (MethodIntrospector.MetadataLookup<RequestMappingInfo>)
                    method -> getMappingForMethod(method, controller));
        }
    }

    static ArchRule organizationRoutesRequirePermission() {
        var mappings = new Mappings();
        return classes()
                .that(CONTROLLERS)
                .should(new ArchCondition<>("protect every organization route with @RequiresOrg") {
                    @Override
                    public void check(JavaClass controller, ConditionEvents events) {
                        mappings.forController(controller.reflect()).forEach((method, mapping) -> {
                            boolean annotated = AnnotatedElementUtils.hasAnnotation(method, RequiresOrg.class);
                            for (var path : mapping.getPatternValues()) {
                                TenantRoute.violation(
                                                path,
                                                annotated,
                                                AnnotatedElementUtils.hasAnnotation(method, RequiresWorkspace.class))
                                        .ifPresent(reason -> events.add(SimpleConditionEvent.violated(
                                                method, method + " " + path + " " + reason)));
                            }
                        });
                    }
                })
                .allowEmptyShould(true);
    }

    static ArchRule postRetryPolicies() {
        var mappings = new Mappings();
        return classes()
                .that(CONTROLLERS)
                .should(new ArchCondition<>("declare exactly one retry policy on every POST") {
                    @Override
                    public void check(JavaClass controller, ConditionEvents events) {
                        mappings.forController(controller.reflect()).forEach((method, mapping) -> {
                            var verbs = mapping.getMethodsCondition().getMethods();
                            // An unrestricted @RequestMapping accepts POST too.
                            if (!verbs.isEmpty() && !verbs.contains(RequestMethod.POST)) {
                                return;
                            }
                            boolean optedIn = AnnotatedElementUtils.hasAnnotation(method, Idempotent.class);
                            var optOut = AnnotatedElementUtils.findMergedAnnotation(method, NotIdempotent.class);
                            if (optedIn == (optOut != null)) {
                                events.add(SimpleConditionEvent.violated(
                                        method, method + " needs exactly one POST retry policy"));
                            } else if (optOut != null && optOut.reason().isBlank()) {
                                events.add(SimpleConditionEvent.violated(
                                        method, method + " needs a non-blank @NotIdempotent reason"));
                            }
                        });
                    }
                })
                .allowEmptyShould(true);
    }

    static ArchRule versionedRoutes() {
        var mappings = new Mappings();
        return classes()
                .that(CONTROLLERS)
                .should(new ArchCondition<>("use /v1/ or /ops/v1/ for every route") {
                    @Override
                    public void check(JavaClass controller, ConditionEvents events) {
                        mappings.forController(controller.reflect()).forEach((method, mapping) -> {
                            for (var path : mapping.getPatternValues()) {
                                if (!path.startsWith("/v1/") && !path.startsWith("/ops/v1/")) {
                                    events.add(SimpleConditionEvent.violated(method, method + " maps to " + path));
                                }
                            }
                        });
                    }
                })
                .allowEmptyShould(true);
    }

    static ArchRule uniquePublicSchemaNames() {
        var mappings = new Mappings();
        return classes()
                .that(CONTROLLERS)
                .should(new ArchCondition<>("use unique record names in public API schemas") {
                    private final Map<String, Class<?>> names = new HashMap<>();

                    @Override
                    public void check(JavaClass controller, ConditionEvents events) {
                        Class<?> type = controller.reflect();
                        mappings.forController(type).forEach((method, mapping) -> {
                            if (mapping.getPatternValues().stream().anyMatch(path -> path.startsWith("/v1/"))) {
                                checkSchema(
                                        GenericTypeResolver.resolveType(method.getGenericReturnType(), type), events);
                                for (var parameter : method.getGenericParameterTypes()) {
                                    checkSchema(GenericTypeResolver.resolveType(parameter, type), events);
                                }
                            }
                        });
                    }

                    private void checkSchema(Type type, ConditionEvents events) {
                        if (type instanceof ParameterizedType generic) {
                            checkSchema(generic.getRawType(), events);
                            for (var argument : generic.getActualTypeArguments()) {
                                checkSchema(argument, events);
                            }
                        } else if (type instanceof Class<?> raw) {
                            var dto = raw.isArray() ? raw.componentType() : raw;
                            if (!dto.isRecord()) {
                                return;
                            }
                            var previous = names.putIfAbsent(dto.getSimpleName(), dto);
                            if (previous == null) {
                                for (var field : dto.getRecordComponents()) {
                                    checkSchema(field.getGenericType(), events);
                                }
                            } else if (previous != dto) {
                                events.add(SimpleConditionEvent.violated(
                                        dto,
                                        previous.getName() + " and " + dto.getName() + " share schema name "
                                                + dto.getSimpleName()));
                            }
                        }
                    }
                })
                .allowEmptyShould(true);
    }

    private static String webPackages(String root) {
        return root + ".(*).internal.web..";
    }

    static ArchRule controllersBelongInWeb(String root) {
        return classes()
                .that(CONTROLLERS)
                .should()
                .resideInAPackage(webPackages(root))
                .allowEmptyShould(true);
    }

    static ArchRule handlersReturnWebDtos(String root) {
        var web = PackageMatcher.of(webPackages(root));
        return classes()
                .that(CONTROLLERS)
                .should(new ArchCondition<>("return web DTOs from request-mapped methods") {
                    @Override
                    public void check(JavaClass controller, ConditionEvents events) {
                        Class<?> type = controller.reflect();
                        for (var method : MethodIntrospector.selectMethods(type, REQUEST_MAPPINGS)) {
                            Type response = GenericTypeResolver.resolveType(method.getGenericReturnType(), type);
                            if (!isDtoResponse(response, web)) {
                                events.add(SimpleConditionEvent.violated(
                                        method,
                                        method.toGenericString() + " has an invalid response type: "
                                                + response.getTypeName()));
                            }
                        }
                    }
                })
                .allowEmptyShould(true);
    }

    private static boolean isDtoResponse(Type type, PackageMatcher web) {
        if (type instanceof ParameterizedType generic && generic.getRawType() instanceof Class<?> raw) {
            return (WRAPPERS.contains(raw) || isWebRecord(raw, web))
                    && Arrays.stream(generic.getActualTypeArguments())
                            .allMatch(argument -> isDtoResponse(argument, web));
        }
        return type == void.class
                || type == Void.class
                || (type instanceof Class<?> raw && raw.getTypeParameters().length == 0 && isWebRecord(raw, web));
    }

    private static boolean isWebRecord(Class<?> type, PackageMatcher web) {
        return type.isRecord() && web.matches(type.getPackageName());
    }

    static ArchRule webCannotUseStore(String root) {
        return noClasses()
                .that()
                .resideInAPackage(webPackages(root))
                .should()
                .dependOnClassesThat()
                .resideInAPackage(root + ".(*).internal.store..")
                .allowEmptyShould(true);
    }

    static ArchRule dtoFieldsUseUuidForSharedIds(String root) {
        return fields().that()
                .areDeclaredInClassesThat(RECORDS.and(resideInAPackage(webPackages(root))))
                .and()
                .areNotStatic()
                .should(new ArchCondition<>("use UUID for shared IDs") {
                    @Override
                    public void check(JavaField field, ConditionEvents events) {
                        for (var type : field.getType().getAllInvolvedRawTypes()) {
                            if (SHARED_IDS.contains(type.getBaseComponentType().getName())) {
                                events.add(SimpleConditionEvent.violated(
                                        field, field.getFullName() + " must use UUID in place of " + type.getName()));
                            }
                        }
                    }
                })
                .allowEmptyShould(true);
    }
}
