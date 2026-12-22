package com.lalo.shared.internal.web;

import static com.lalo.shared.CommonErrorCode.FORBIDDEN;

import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.responses.ApiResponse;
import java.lang.reflect.Method;
import java.util.Arrays;
import java.util.stream.Stream;
import org.springdoc.core.customizers.OperationCustomizer;
import org.springdoc.core.filters.OpenApiMethodFilter;
import org.springdoc.core.models.GroupedOpenApi;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.web.bind.annotation.RequestMapping;

/** TRD 9.1: the private operations document at /v3/api-docs/operations. The public one stays at /v3/api-docs.
 *  Do not set springdoc.paths-to-match: springdoc 3.2 applies it to every group and ignores the group's paths. */
@Configuration(proxyBeanMethods = false)
@ConditionalOnBooleanProperty("springdoc.api-docs.enabled")
class OperationsOpenApiConfiguration {
    static final String GROUP = "operations";

    /** springdoc applies a plain method filter to the public document only, never to a group. */
    @Bean
    OpenApiMethodFilter publicOperations() {
        return method -> !isOperation(method);
    }

    @Bean
    GroupedOpenApi operationsDocument(
            OpenApiConfiguration common, @Qualifier("problemResponses") OperationCustomizer problems) {
        return GroupedOpenApi.builder()
                .group(GROUP)
                .pathsToMatch("/ops/v1/**")
                .addOperationCustomizer(problems)
                .addOperationCustomizer((operation, handler) -> {
                    operation
                            .getResponses()
                            .putIfAbsent("403", new ApiResponse().$ref("#/components/responses/" + FORBIDDEN.code()));
                    return operation;
                })
                .addOpenApiCustomizer(api -> {
                    common.customise(api);
                    api.getComponents().addResponses(FORBIDDEN.code(), OpenApiConfiguration.problemResponse(FORBIDDEN));
                    api.setInfo(new Info()
                            .title("Lalo operations API")
                            .version("1")
                            .description("Internal. Use a token of realm lalo-ops with the role lalo-operator."));
                })
                .build();
    }

    static boolean isOperation(Method method) {
        return Stream.of(method.getDeclaringClass(), method)
                .map(element -> AnnotatedElementUtils.findMergedAnnotation(element, RequestMapping.class))
                .filter(mapping -> mapping != null)
                .flatMap(mapping -> Arrays.stream(mapping.path()))
                .anyMatch(path -> path.startsWith("/ops/"));
    }
}
