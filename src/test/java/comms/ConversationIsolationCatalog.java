package comms;

import fixture.isolation.conversation.ConversationCase;
import fixture.isolation.conversation.ConversationCase.*;
import java.util.*;

final class ConversationIsolationCatalog {
    static final List<ConversationCase> CASES = List.of(
            new Search("GET /v1/workspaces/{workspaceId}/search/messages", "/conversationId"),
            new ById(
                    "PATCH /v1/workspaces/{workspaceId}/conversations/{id}",
                    EnumSet.allOf(Kind.class),
                    Map.of("name", "Rename")),
            new ById(
                    "DELETE /v1/workspaces/{workspaceId}/conversations/{id}/members/{userId}",
                    EnumSet.allOf(Kind.class),
                    null),
            new ById("POST /v1/workspaces/{workspaceId}/conversations/{id}/leave", EnumSet.allOf(Kind.class), null),
            new ById(
                    "POST /v1/workspaces/{workspaceId}/conversations/{id}/members",
                    EnumSet.allOf(Kind.class),
                    Map.of("userIds", List.of("0193a2c4-3333-7000-8000-0123456789ab"))),
            new NoConversation(
                    "POST /v1/workspaces/{workspaceId}/conversations/groups",
                    "GRP-01 creates a new group without a conversation ID."),
            new ById("GET /v1/workspaces/{workspaceId}/conversations/{id}/members", EnumSet.allOf(Kind.class), null),
            new ById(
                    "PUT /v1/workspaces/{workspaceId}/conversations/{id}/read",
                    EnumSet.allOf(Kind.class),
                    Map.of("lastReadSeq", 1)),
            new ById(
                    "PATCH /v1/workspaces/{workspaceId}/conversations/{id}/messages/{messageId}",
                    EnumSet.allOf(Kind.class),
                    Map.of("text", "Intruder")),
            new ById(
                    "DELETE /v1/workspaces/{workspaceId}/conversations/{id}/messages/{messageId}",
                    EnumSet.allOf(Kind.class),
                    null),
            new Listing("GET /v1/workspaces/{workspaceId}/conversations", "/id"),
            new NoConversation(
                    "POST /v1/workspaces/{workspaceId}/conversations/direct",
                    "CHT-01: Opens only the caller's DM. The request has no conversation ID."),
            new ById(
                    "POST /v1/workspaces/{workspaceId}/conversations/{id}/messages",
                    EnumSet.allOf(Kind.class),
                    Map.of("clientMessageId", "0193a2c4-9999-7000-8000-0123456789ab", "text", "Intruder")),
            new ById("GET /v1/workspaces/{workspaceId}/conversations/{id}", EnumSet.allOf(Kind.class), null),
            new ById("GET /v1/workspaces/{workspaceId}/conversations/{id}/messages", EnumSet.allOf(Kind.class), null));
}
