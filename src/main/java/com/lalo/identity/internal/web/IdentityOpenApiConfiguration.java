package com.lalo.identity.internal.web;

import com.lalo.identity.CurrentUser;
import com.lalo.identity.internal.IdentityErrorCode;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.responses.ApiResponse;
import io.swagger.v3.oas.models.responses.ApiResponses;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springdoc.core.utils.SpringDocUtils;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
@ConditionalOnBooleanProperty("springdoc.api-docs.enabled")
class IdentityOpenApiConfiguration {
    @Bean
    OpenApiCustomizer accountResponses() {
        SpringDocUtils.getConfig().addRequestWrapperToIgnore(CurrentUser.class);
        return api -> {
            var unverified = IdentityErrorCode.EMAIL_NOT_VERIFIED;
            var conflict = "PROFILE_EMAIL_CONFLICT";
            api.getComponents()
                    .addResponses(unverified.code(), problem(unverified.title()))
                    .addResponses(conflict, problem("We could not set up your profile. Contact support."));
            for (var path : api.getPaths().values()) {
                for (var operation : path.readOperations()) {
                    var security = operation.getSecurity() == null ? api.getSecurity() : operation.getSecurity();
                    if (security.stream().noneMatch(entry -> entry.containsKey("bearerAuth"))) continue;
                    var responses = operation.getResponses();
                    addProblem(responses, "403", unverified.code());
                    addProblem(responses, "409", conflict);
                }
            }
        };
    }

    private static void addProblem(ApiResponses responses, String status, String code) {
        var existing = responses.putIfAbsent(status, new ApiResponse().$ref("#/components/responses/" + code));
        if (existing == null) return;
        var description = existing.getDescription() == null ? existing.get$ref() : existing.getDescription();
        existing.setDescription(description + " This can also mean " + code + ".");
        if (existing.getHeaders() != null && existing.getHeaders().containsKey("Retry-After")) {
            existing.getHeaders().get("Retry-After").required(false);
        }
    }

    private static ApiResponse problem(String description) {
        return new ApiResponse()
                .description(description)
                .content(new Content()
                        .addMediaType(
                                "application/problem+json",
                                new MediaType().schema(new Schema<>().$ref("#/components/schemas/Problem"))));
    }
}
