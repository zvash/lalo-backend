package fixture.isolation.conversation;

import fixture.isolation.*;
import java.util.*;

public sealed interface ConversationCase {
    String key();

    enum Kind {
        DIRECT,
        GROUP,
        CLOSED_GROUP
    }

    enum Outsider {
        NEVER_JOINED,
        LEFT_GROUP,
        REMOVED_FROM_GROUP,
        LEFT_ORGANIZATION,
        REJOINED_BEFORE_CLEANUP
    }

    record ById(String key, Set<Kind> kinds, Object body) implements ConversationCase {}

    record Search(String key, String idPointer) implements ConversationCase {}

    record Listing(String key, String idPointer) implements ConversationCase {}

    record NoConversation(String key, String reason) implements ConversationCase {}

    static boolean applies(Operation op) {
        return Arrays.asList(op.path().split("/")).contains("conversations")
                || op.parameters().stream()
                        .anyMatch(p -> p.name().equals("conversationId")
                                && Set.of("path", "query").contains(p.in()));
    }

    static List<String> findings(ApiDocument doc, List<ConversationCase> entries) {
        var issues = new ArrayList<String>();
        var seen = new HashSet<String>();
        for (var entry : entries) {
            var op = doc.get(entry.key());
            if (op == null || !applies(op) || !seen.add(entry.key())) {
                issues.add("Stale or duplicate conversation case " + entry.key());
                continue;
            }
            boolean byPath = op.path().contains("{conversationId}") || op.path().contains("/conversations/{id}");
            boolean valid =
                    switch (entry) {
                        case ById c ->
                            !c.kinds().isEmpty()
                                    && (byPath || op.has("conversationId"))
                                    && (!op.bodyRequired() && c.body() == null
                                            || c.body() != null && doc.valid(op, c.body()));
                        case Search c ->
                            op.method().equals("GET")
                                    && !Arrays.asList(op.path().split("/")).contains("conversations")
                                    && op.parameters().stream()
                                            .anyMatch(p -> p.name().equals("conversationId") && p.in().equals("query"))
                                    && c.idPointer().equals("/conversationId");
                        case Listing c ->
                            !byPath
                                    && !op.has("conversationId")
                                    && c.idPointer().startsWith("/")
                                    && op.method().equals("GET");
                        case NoConversation c ->
                            !byPath
                                    && !op.has("conversationId")
                                    && !c.reason().isBlank()
                                    && op.method().equals("POST");
                    };
            if (!valid) issues.add("Invalid conversation case " + entry.key());
        }
        for (var op : doc.operations())
            if (applies(op) && !seen.contains(op.key())) issues.add("No conversation case for " + op.key());
        return issues;
    }
}
