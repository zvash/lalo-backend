package comms.identity.internal.web;

import comms.identity.CurrentUser;
import comms.identity.RequiresOrg;
import comms.identity.RequiresWorkspace;
import comms.identity.internal.IdentityErrorCode;
import comms.identity.internal.access.RolePermissions;
import comms.identity.spi.OrganizationRole;
import comms.shared.CommonErrorCode;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.responses.ApiResponse;
import io.swagger.v3.oas.models.responses.ApiResponses;
import java.util.Locale;
import java.util.stream.Collectors;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springdoc.core.customizers.OperationCustomizer;
import org.springdoc.core.utils.SpringDocUtils;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration(proxyBeanMethods = false)
@ConditionalOnBooleanProperty("springdoc.api-docs.enabled")
class IdentityOpenApiConfiguration {
    @Bean
    OperationCustomizer permissionNotes() {
        return (operation, handler) -> {
            var org = handler.getMethodAnnotation(RequiresOrg.class);
            var workspace = handler.getMethodAnnotation(RequiresWorkspace.class);
            comms.identity.Permission required =
                    org != null ? org.value() : workspace != null ? workspace.value() : null;
            if (required == null) return operation;
            operation.addExtension("x-permission", required.name());
            var roles = RolePermissions.rolesWith(required);
            var names = roles.stream()
                    .map(role ->
                            role.name().charAt(0) + role.name().substring(1).toLowerCase(Locale.ROOT))
                    .collect(Collectors.joining(", "));
            var extra =
                    switch (required.name()) {
                        case "ORG_UPDATE" -> " Changing the slug also requires ORG_UPDATE_SLUG.";
                        case "MEMBER_INVITE" -> " Inviting an Admin also requires ADMIN_INVITE.";
                        case "MEMBER_REMOVE" -> " Removing an Admin or Owner also requires ADMIN_REMOVE.";

                        default -> "";
                    };
            var prefix = operation.getDescription() == null ? "" : operation.getDescription() + " ";
            operation.setDescription(prefix + "Requires the " + required + " permission (" + names + ")." + extra);
            var responses = operation.getResponses();
            addProblem(responses, "404", IdentityErrorCode.ORGANIZATION_NOT_FOUND.code());
            addProblem(responses, "403", IdentityErrorCode.NOT_A_MEMBER.code());
            if (roles.size() != OrganizationRole.values().length || !extra.isEmpty())
                addProblem(responses, "403", CommonErrorCode.FORBIDDEN.code());
            return operation;
        };
    }

    @Bean
    OpenApiCustomizer accountResponses() {
        SpringDocUtils.getConfig().addRequestWrapperToIgnore(CurrentUser.class);
        return api -> {
            var unverified = IdentityErrorCode.EMAIL_NOT_VERIFIED;
            var conflict = "PROFILE_EMAIL_CONFLICT";
            api.getComponents()
                    .addResponses(unverified.code(), problem(unverified.title()))
                    .addResponses(conflict, problem("We could not set up your profile. Contact support."));
            if (api.getPaths().values().stream()
                    .flatMap(path -> path.readOperations().stream())
                    .anyMatch(op ->
                            op.getExtensions() != null && op.getExtensions().containsKey("x-permission"))) {
                for (var error : java.util.List.of(
                        IdentityErrorCode.NOT_A_MEMBER,
                        IdentityErrorCode.ORGANIZATION_NOT_FOUND,
                        CommonErrorCode.FORBIDDEN))
                    api.getComponents().addResponses(error.code(), problem(error.title()));
            }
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
        var description = existing.getDescription() == null
                ? existing.get$ref().substring(existing.get$ref().lastIndexOf('/') + 1) + "."
                : existing.getDescription();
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
