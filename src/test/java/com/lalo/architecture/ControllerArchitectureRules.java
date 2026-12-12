package com.lalo.architecture;

import static com.tngtech.archunit.base.DescribedPredicate.describe;
import static com.tngtech.archunit.core.domain.JavaClass.Predicates.RECORDS;
import static com.tngtech.archunit.core.domain.JavaClass.Predicates.resideInAPackage;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.fields;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import com.lalo.shared.ConversationId;
import com.lalo.shared.CursorPage;
import com.lalo.shared.OrgId;
import com.lalo.shared.UserId;
import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaField;
import com.tngtech.archunit.core.domain.PackageMatcher;
import com.tngtech.archunit.lang.ArchCondition;
import com.tngtech.archunit.lang.ArchRule;
import com.tngtech.archunit.lang.ConditionEvents;
import com.tngtech.archunit.lang.SimpleConditionEvent;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.Type;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import org.springframework.core.GenericTypeResolver;
import org.springframework.core.MethodIntrospector;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.util.ReflectionUtils.MethodFilter;
import org.springframework.web.bind.annotation.RequestMapping;

final class ControllerArchitectureRules {

    private static final DescribedPredicate<JavaClass> CONTROLLERS = describe(
            "are Spring MVC controllers",
            type -> !type.isAnnotation() && AnnotatedElementUtils.hasAnnotation(type.reflect(), Controller.class));
    private static final Set<Class<?>> WRAPPERS = Set.of(ResponseEntity.class, List.class, CursorPage.class);
    private static final Set<String> SHARED_IDS =
            Set.of(OrgId.class.getName(), UserId.class.getName(), ConversationId.class.getName());
    private static final MethodFilter REQUEST_MAPPINGS =
            method -> AnnotatedElementUtils.hasAnnotation(method, RequestMapping.class);

    private ControllerArchitectureRules() {}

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
