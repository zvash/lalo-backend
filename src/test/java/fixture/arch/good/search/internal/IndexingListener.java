package fixture.arch.good.search.internal;

import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.scheduling.annotation.Async;

class IndexingListener {
    @ApplicationModuleListener(id = "search.index-message")
    @Async("listenerExecutor")
    void index(String event) {}

    @ApplicationModuleListener(id = "search.index.remove-v2")
    @Async("listenerExecutor")
    void remove(String event) {}
}
