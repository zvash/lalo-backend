package com.lalo;

import fixture.isolation.conversation.ConversationCase;
import fixture.isolation.conversation.ConversationCase.*;
import java.util.*;

final class ConversationIsolationCatalog {
    static final List<ConversationCase> CASES = List.of(
            new ById("PUT /v1/orgs/{orgId}/conversations/{id}/read", Set.of(Kind.DIRECT), Map.of("lastReadSeq", 1)),
            new ById(
                    "PATCH /v1/orgs/{orgId}/conversations/{id}/messages/{messageId}",
                    Set.of(Kind.DIRECT),
                    Map.of("text", "Intruder")),
            new ById("DELETE /v1/orgs/{orgId}/conversations/{id}/messages/{messageId}", Set.of(Kind.DIRECT), null),
            new Listing("GET /v1/orgs/{orgId}/conversations", "/id"),
            new NoConversation(
                    "POST /v1/orgs/{orgId}/conversations/direct",
                    "CHT-01: Opens only the caller's DM. The request has no conversation ID."),
            new ById(
                    "POST /v1/orgs/{orgId}/conversations/{id}/messages",
                    Set.of(Kind.DIRECT),
                    Map.of("clientMessageId", "0193a2c4-9999-7000-8000-0123456789ab", "text", "Intruder")),
            new ById("GET /v1/orgs/{orgId}/conversations/{id}", Set.of(Kind.DIRECT), null),
            new ById("GET /v1/orgs/{orgId}/conversations/{id}/messages", Set.of(Kind.DIRECT), null));
}
