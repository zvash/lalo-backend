package com.lalo.realtime.internal.web;

import static com.lalo.realtime.internal.RealtimeErrorCode.REALTIME_UNAVAILABLE;

import io.swagger.v3.oas.models.headers.Header;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.IntegerSchema;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.media.Schema;
import io.swagger.v3.oas.models.responses.ApiResponse;
import java.math.BigDecimal;
import org.springdoc.core.customizers.OperationCustomizer;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpHeaders;

@Configuration(proxyBeanMethods = false)
@ConditionalOnBooleanProperty("springdoc.api-docs.enabled")
class RealtimeOpenApiConfiguration {
    @Bean
    OperationCustomizer realtimeUnavailableResponse() {
        return (operation, handler) -> {
            if (handler.getBeanType() == TicketController.class) {
                operation
                        .getResponses()
                        .addApiResponse(
                                "503",
                                new ApiResponse()
                                        .description(REALTIME_UNAVAILABLE.title())
                                        .content(new Content()
                                                .addMediaType(
                                                        org.springframework.http.MediaType
                                                                .APPLICATION_PROBLEM_JSON_VALUE,
                                                        new MediaType()
                                                                .schema(new Schema<>()
                                                                        .$ref("#/components/schemas/Problem"))))
                                        .addHeaderObject(
                                                HttpHeaders.RETRY_AFTER,
                                                new Header()
                                                        .description("Seconds to wait before retrying.")
                                                        .required(true)
                                                        .schema(new IntegerSchema().minimum(BigDecimal.ONE))));
            }
            return operation;
        };
    }
}
