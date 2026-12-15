package com.lalo.chat.internal.web;

import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.context.annotation.*;

@Configuration(proxyBeanMethods = false)
@ConditionalOnBooleanProperty("springdoc.api-docs.enabled")
class ChatOpenApiConfiguration {
    @Bean
    OpenApiCustomizer conversationErrors() {
        return api -> api.getPaths().forEach((path, item) -> {
            if (path.contains("/conversations/{id}"))
                item.readOperations().forEach(operation -> {
                    var response = operation.getResponses().get("404");
                    if (path.endsWith("/{messageId}")) {
                        response.setDescription("ORGANIZATION_NOT_FOUND, CONVERSATION_NOT_FOUND or MESSAGE_NOT_FOUND.");
                        operation
                                .getResponses()
                                .get("403")
                                .setDescription("NOT_A_MEMBER or FORBIDDEN. You can only change your own messages.");
                    } else response.setDescription("ORGANIZATION_NOT_FOUND or CONVERSATION_NOT_FOUND.");
                });
        });
    }
}
