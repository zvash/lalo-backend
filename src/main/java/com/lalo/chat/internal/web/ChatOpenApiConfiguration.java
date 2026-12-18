package com.lalo.chat.internal.web;

import io.swagger.v3.oas.models.media.Schema;
import java.util.List;
import java.util.Set;
import org.springdoc.core.customizers.OpenApiCustomizer;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.context.annotation.*;

@Configuration(proxyBeanMethods = false)
@ConditionalOnBooleanProperty("springdoc.api-docs.enabled")
class ChatOpenApiConfiguration {
    @Bean
    OpenApiCustomizer conversationErrors() {
        return api -> api.getPaths().forEach((path, item) -> {
            if (path.endsWith("/conversations/groups")) {
                var responses = item.getPost().getResponses();
                responses.get("409").setDescription("GROUP_FULL or IDEMPOTENCY_KEY_IN_USE.");
                responses
                        .get("422")
                        .setDescription("NOT_ACTIVE_MEMBERS with indexed memberIds errors or IDEMPOTENCY_KEY_REUSED.");
            }
            if (path.endsWith("/conversations/{id}/members") && item.getPost() != null) {
                var responses = item.getPost().getResponses();
                responses
                        .get("403")
                        .setDescription("NOT_A_MEMBER, FORBIDDEN or REMOVED_BY_CREATOR with indexed userIds errors.");
                responses.get("409").setDescription("NOT_A_GROUP, GROUP_FULL or IDEMPOTENCY_KEY_IN_USE.");
                responses
                        .get("422")
                        .setDescription("NOT_ACTIVE_MEMBERS with indexed userIds errors or IDEMPOTENCY_KEY_REUSED.");
            }
            if (path.endsWith("/conversations/{id}") && item.getPatch() != null)
                item.getPatch()
                        .getResponses()
                        .get("403")
                        .setDescription("NOT_A_MEMBER, FORBIDDEN or NOT_GROUP_CREATOR.");
            if (path.contains("/conversations/{id}"))
                item.readOperations().forEach(operation -> {
                    var response = operation.getResponses().get("404");
                    if (path.endsWith("/members/{userId}")) {
                        response.setDescription(
                                "ORGANIZATION_NOT_FOUND, CONVERSATION_NOT_FOUND or NOT_A_GROUP_MEMBER.");
                        operation
                                .getResponses()
                                .get("403")
                                .setDescription("NOT_A_MEMBER, FORBIDDEN or NOT_GROUP_CREATOR.");
                    } else if (path.endsWith("/{messageId}")) {
                        response.setDescription("ORGANIZATION_NOT_FOUND, CONVERSATION_NOT_FOUND or MESSAGE_NOT_FOUND.");
                        operation
                                .getResponses()
                                .get("403")
                                .setDescription("NOT_A_MEMBER or FORBIDDEN. You can only change your own messages.");
                    } else response.setDescription("ORGANIZATION_NOT_FOUND or CONVERSATION_NOT_FOUND.");
                });
        });
    }
    // A reference alone excludes JSON null in OpenAPI 3.1.
    @Bean
    OpenApiCustomizer nullableSummaryFields() {
        return api -> {
            Schema<?> summary = api.getComponents().getSchemas().get("ConversationResponse");
            if (summary == null) return;
            for (var model : List.of("ConversationResponse", "MessageResponse", "MessagePreviewResponse")) {
                summary = api.getComponents().getSchemas().get(model);
                if (summary == null) continue;
                for (var name : model.equals("ConversationResponse")
                        ? List.of("otherUser", "lastMessage")
                        : List.of("system")) {
                    var ref = summary.getProperties().get(name);
                    var empty = new Schema<>().types(Set.of("null"));
                    summary.addProperty(name, new Schema<>().oneOf(List.of(ref, empty)));
                }
            }
        };
    }
}
