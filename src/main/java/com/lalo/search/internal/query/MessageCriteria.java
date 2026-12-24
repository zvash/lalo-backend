package com.lalo.search.internal.query;

import com.lalo.shared.ConversationId;
import com.lalo.shared.UserId;
import java.time.Instant;
import java.util.Set;
import org.jspecify.annotations.Nullable;

public record MessageCriteria(
        @Nullable String text,
        Set<String> usernames,
        @Nullable UserId from,
        @Nullable UserId with,
        @Nullable ConversationId conversationId,
        @Nullable Instant notBefore,
        @Nullable Instant before,
        MessageSort sort) {
    public MessageCriteria {
        usernames = Set.copyOf(usernames);
    }

    public static MessageCriteria of(
            ParsedQuery q,
            @Nullable UserId from,
            @Nullable UserId with,
            @Nullable ConversationId conversationId,
            @Nullable Instant after,
            @Nullable Instant before,
            MessageSort sort) {
        return new MessageCriteria(
                q.text(),
                q.usernames(),
                from,
                with,
                conversationId,
                QueryParser.later(q.notBefore(), after),
                QueryParser.earlier(q.before(), before),
                q.text() == null ? MessageSort.DATE : sort);
    }

    String digest() {
        return SearchCursors.digest(
                "messages",
                sort,
                text,
                new java.util.TreeSet<>(usernames),
                from,
                with,
                conversationId,
                notBefore,
                before);
    }

    @Override
    public String toString() {
        return "MessageCriteria[redacted]";
    }
}
