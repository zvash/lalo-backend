package comms.shared.internal.web;

import static comms.shared.CommonErrorCode.*;
import static org.springframework.http.MediaType.APPLICATION_PROBLEM_JSON_VALUE;

import comms.shared.CommonErrorCode;
import comms.shared.Idempotent;
import comms.shared.RateLimited;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.headers.Header;
import io.swagger.v3.oas.models.info.Info;
import io.swagger.v3.oas.models.media.ArraySchema;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.IntegerSchema;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.media.ObjectSchema;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.media.StringSchema;
import io.swagger.v3.oas.models.parameters.HeaderParameter;
import io.swagger.v3.oas.models.responses.ApiResponse;
import io.swagger.v3.oas.models.security.SecurityRequirement;
import io.swagger.v3.oas.models.security.SecurityScheme;
import io.swagger.v3.oas.models.servers.Server;
import java.math.BigDecimal;
import java.util.Arrays;
import java.util.List;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springdoc.core.customizers.OperationCustomizer;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.method.HandlerMethod;

@Configuration(proxyBeanMethods = false)
@ConditionalOnBooleanProperty("springdoc.api-docs.enabled")
@Order(0)
class OpenApiConfiguration implements OpenApiCustomizer {
    private static final String BEARER = "bearerAuth";
    private static final List<CommonErrorCode> ERRORS =
            List.of(VALIDATION_FAILED, UNAUTHENTICATED, NOT_FOUND, PAYLOAD_TOO_LARGE, INTERNAL_ERROR);

    // Set default and public route security before modules add bearer-specific responses.
    @Override
    public void customise(OpenAPI api) {
        api.setInfo(
                new Info()
                        .title("Messaging API")
                        .version("1")
                        .description(
                                "See the [Realtime WebSocket protocol](./realtime/asyncapi.yaml) for ticket use, events and reconnects."));
        api.setServers(List.of(new Server().url("/")));
        api.setSecurity(List.of(new SecurityRequirement().addList(BEARER)));
        var preview = api.getPaths().get("/v1/invitations/{token}");
        if (preview != null && preview.getGet() != null) {
            preview.getGet().setSecurity(List.of());
            preview.getGet().getResponses().remove("401");
        }

        var components = api.getComponents()
                .addSecuritySchemes(
                        BEARER,
                        new SecurityScheme()
                                .type(SecurityScheme.Type.HTTP)
                                .scheme("bearer")
                                .bearerFormat("JWT"))
                .addSchemas("Problem", problem())
                .addSchemas("FieldViolation", fieldViolation())
                .addSchemas(
                        "ValidationProblem",
                        new ObjectSchema()
                                .addAllOfItem(schemaRef("Problem"))
                                .required(List.of("errors"))
                                .addProperty("errors", new ArraySchema().items(schemaRef("FieldViolation"))));
        for (var error : ERRORS) components.addResponses(error.code(), problemResponse(error));
    }

    static ApiResponse problemResponse(CommonErrorCode error) {
        var schema = error == VALIDATION_FAILED ? "ValidationProblem" : "Problem";
        return new ApiResponse()
                .description(error.title())
                .content(new Content()
                        .addMediaType(APPLICATION_PROBLEM_JSON_VALUE, new MediaType().schema(schemaRef(schema))));
    }

    @Bean
    OperationCustomizer problemResponses() {
        return (operation, handler) -> {
            for (var error : ERRORS) {
                if (error == PAYLOAD_TOO_LARGE && operation.getRequestBody() == null) {
                    continue;
                }
                // NOT_FOUND covers unknown routes. A fixed path has no resource ID to look up.
                if (error == NOT_FOUND && !hasPathVariable(handler)) {
                    continue;
                }
                operation
                        .getResponses()
                        .putIfAbsent(
                                Integer.toString(error.httpStatus()),
                                new ApiResponse().$ref("#/components/responses/" + error.code()));
            }
            if (handler.hasMethodAnnotation(Idempotent.class)) {
                operation.addParametersItem(new HeaderParameter()
                        .name(Idempotent.HEADER)
                        .required(true)
                        .schema(new StringSchema().format("uuid"))
                        .description("Use one UUID for each request. Send the same UUID when you retry."));
                operation.getResponses().putIfAbsent("409", withRetryAfter(IDEMPOTENCY_KEY_IN_USE));
                operation.getResponses().putIfAbsent("422", retryProblem(IDEMPOTENCY_KEY_REUSED));
            }
            if (handler.hasMethodAnnotation(RateLimited.class)) {
                operation.getResponses().putIfAbsent("429", withRetryAfter(RATE_LIMITED));
            }
            return operation;
        };
    }

    private static ApiResponse withRetryAfter(CommonErrorCode error) {
        return retryProblem(error)
                .addHeaderObject(
                        "Retry-After",
                        new Header()
                                .description("Seconds to wait before retrying.")
                                .required(true)
                                .schema(new IntegerSchema().minimum(BigDecimal.ONE)));
    }

    private static ApiResponse retryProblem(CommonErrorCode error) {
        return new ApiResponse()
                .description(error.title())
                .content(new Content()
                        .addMediaType(APPLICATION_PROBLEM_JSON_VALUE, new MediaType().schema(schemaRef("Problem"))));
    }

    private static Schema<?> schemaRef(String name) {
        return new Schema<>().$ref("#/components/schemas/" + name);
    }

    private static Schema<?> problem() {
        return new ObjectSchema()
                .required(List.of("type", "title", "status", "code", "traceId"))
                .addProperty("type", new StringSchema().format("uri"))
                .addProperty("title", new StringSchema())
                .addProperty("status", new IntegerSchema())
                .addProperty("detail", new StringSchema())
                .addProperty("instance", new StringSchema().format("uri-reference"))
                .addProperty(
                        "code",
                        new StringSchema()
                                .pattern("^[A-Z][A-Z0-9_]*$")
                                .description("Stable error code. Apps use it to translate the error."))
                .addProperty("traceId", new StringSchema().pattern("^[0-9a-f]{32}$"));
    }

    private static Schema<?> fieldViolation() {
        return new ObjectSchema()
                .required(List.of("field", "reason", "message"))
                .addProperty("field", new StringSchema())
                .addProperty("reason", new StringSchema())
                .addProperty("message", new StringSchema());
    }

    private static boolean hasPathVariable(HandlerMethod handler) {
        return Arrays.stream(handler.getMethodParameters())
                .anyMatch(parameter -> parameter.hasParameterAnnotation(PathVariable.class));
    }
}
