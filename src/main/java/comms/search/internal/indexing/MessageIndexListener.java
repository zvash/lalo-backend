package comms.search.internal.indexing;

import comms.chat.events.MessageDeleted;
import comms.chat.events.MessageEdited;
import comms.chat.events.MessagePosted;
import comms.search.internal.index.IndexKind;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

/** System messages travel in group events, so they never reach this listener (TRD 6.5). */
@Component
@ConditionalOnBooleanProperty(name = "comms.search.indexing.enabled", matchIfMissing = true)
class MessageIndexListener {
    private final Indexer indexer;
    private final IndexLag lag;

    MessageIndexListener(Indexer indexer, IndexLag lag) {
        this.indexer = indexer;
        this.lag = lag;
    }

    @Async("listenerExecutor")
    @ApplicationModuleListener(id = "search.message-posted")
    void posted(MessagePosted event) {
        indexer.message(event.workspaceId(), event.conversationId(), event.messageId());
        lag.record(IndexKind.MESSAGES, event.createdAt());
    }

    @Async("listenerExecutor")
    @ApplicationModuleListener(id = "search.message-edited")
    void edited(MessageEdited event) {
        indexer.message(event.workspaceId(), event.conversationId(), event.messageId());
        lag.record(IndexKind.MESSAGES, event.editedAt());
    }

    @Async("listenerExecutor")
    @ApplicationModuleListener(id = "search.message-deleted")
    void deleted(MessageDeleted event) {
        indexer.message(event.workspaceId(), event.conversationId(), event.messageId());
        lag.record(IndexKind.MESSAGES, event.deletedAt());
    }
}
