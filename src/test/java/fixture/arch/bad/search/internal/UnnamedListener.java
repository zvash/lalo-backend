package fixture.arch.bad.search.internal;

import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.scheduling.annotation.Async;

class UnnamedListener {
    @ApplicationModuleListener
    @Async("listenerExecutor")
    void missing(String event) {}

    @ApplicationModuleListener(id = "search..index")
    @Async("listenerExecutor")
    void malformed(String event) {}

    @ApplicationModuleListener(id = "chat.index")
    @Async("listenerExecutor")
    void foreign(String event) {}
}

class FirstListener {
    @ApplicationModuleListener(id = "search.index-message")
    @Async("listenerExecutor")
    void index(String event) {}
}

class SecondListener {
    @ApplicationModuleListener(id = "search.index-message")
    @Async("listenerExecutor")
    void index(String event) {}
}
