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
                    response.setDescription("ORGANIZATION_NOT_FOUND or CONVERSATION_NOT_FOUND.");
                });
        });
    }
}
