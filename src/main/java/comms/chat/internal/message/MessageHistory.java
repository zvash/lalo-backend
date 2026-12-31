package comms.chat.internal.message;

import static comms.chat.internal.ChatErrorCode.CONVERSATION_NOT_FOUND;

import comms.chat.internal.store.MessageRepository;
import comms.chat.internal.store.WorkspaceScope;
import comms.shared.*;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

@Service
public class MessageHistory {
    public record Page(
            List<MessageView> items, boolean hasMore, List<comms.chat.internal.conversation.Person> people) {}

    private final WorkspaceScope scope;
    private final MessageRepository messages;

    private final HistoryPeople people;

    MessageHistory(WorkspaceScope scope, MessageRepository messages, HistoryPeople people) {
        this.people = people;
        this.scope = scope;
        this.messages = messages;
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Page page(
            WorkspaceId workspace,
            ConversationId id,
            UserId caller,
            @Nullable Long beforeSeq,
            @Nullable Long afterSeq,
            int limit) {
        scope.enter(workspace);
        var rows = Visibility.orNotFound(
                messages.visibleRange(workspace, id, caller, beforeSeq, afterSeq, limit + 1), CONVERSATION_NOT_FOUND);
        var items = List.copyOf(rows.subList(0, Math.min(rows.size(), limit)));
        return new Page(items, rows.size() > limit, people.page(workspace, items));
    }
}
