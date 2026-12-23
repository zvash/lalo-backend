package com.lalo.search.internal.indexing;

import com.lalo.chat.events.MessageDeleted;
import com.lalo.chat.events.MessageEdited;
import com.lalo.chat.events.MessagePosted;
import com.lalo.search.internal.index.IndexKind;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

/** System messages travel in group events, so they never reach this listener (TRD 6.5). */
@Component
@ConditionalOnBooleanProperty(name = "lalo.search.indexing.enabled", matchIfMissing = true)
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
        indexer.message(event.orgId(), event.conversationId(), event.messageId());
        lag.record(IndexKind.MESSAGES, event.createdAt());
    }

    @Async("listenerExecutor")
    @ApplicationModuleListener(id = "search.message-edited")
    void edited(MessageEdited event) {
        indexer.message(event.orgId(), event.conversationId(), event.messageId());
        lag.record(IndexKind.MESSAGES, event.editedAt());
    }

    @Async("listenerExecutor")
    @ApplicationModuleListener(id = "search.message-deleted")
    void deleted(MessageDeleted event) {
        indexer.message(event.orgId(), event.conversationId(), event.messageId());
        lag.record(IndexKind.MESSAGES, event.deletedAt());
    }
}
