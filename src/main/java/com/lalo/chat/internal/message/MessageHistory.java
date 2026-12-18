package com.lalo.chat.internal.message;

import static com.lalo.chat.internal.ChatErrorCode.CONVERSATION_NOT_FOUND;

import com.lalo.chat.internal.store.MessageRepository;
import com.lalo.chat.internal.store.OrgScope;
import com.lalo.shared.*;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class MessageHistory {
    public record Page(
            List<MessageView> items, boolean hasMore, List<com.lalo.chat.internal.conversation.Person> people) {}

    private final OrgScope scope;
    private final MessageRepository messages;

    private final HistoryPeople people;

    MessageHistory(OrgScope scope, MessageRepository messages, HistoryPeople people) {
        this.people = people;
        this.scope = scope;
        this.messages = messages;
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Page page(
            OrgId org, ConversationId id, UserId caller, @Nullable Long beforeSeq, @Nullable Long afterSeq, int limit) {
        scope.enter(org);
        var rows = Visibility.orNotFound(
                messages.visibleRange(org, id, caller, beforeSeq, afterSeq, limit + 1), CONVERSATION_NOT_FOUND);
        var items = List.copyOf(rows.subList(0, Math.min(rows.size(), limit)));
        return new Page(items, rows.size() > limit, people.page(org, items));
    }
}
