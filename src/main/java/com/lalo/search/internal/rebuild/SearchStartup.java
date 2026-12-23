package com.lalo.search.internal.rebuild;

import com.lalo.search.internal.index.IndexKind;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/** Create the published index versions on a new cluster. Never stop the backend when OpenSearch is down. */
@Component
@ConditionalOnBooleanProperty(name = "lalo.search.indexing.enabled", matchIfMissing = true)
class SearchStartup {
    private final IndexLifecycle lifecycle;

    SearchStartup(IndexLifecycle lifecycle) {
        this.lifecycle = lifecycle;
    }

    @EventListener(ApplicationReadyEvent.class)
    void ready() {
        try {
            for (var kind : IndexKind.values()) lifecycle.ensure(kind);
        } catch (RuntimeException unavailable) {
            LoggerFactory.getLogger(getClass())
                    .warn(
                            "Search indexes are not ready ({}). The first write creates them.",
                            unavailable.getClass().getSimpleName());
        }
    }
}
