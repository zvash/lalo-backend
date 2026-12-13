package fixture.arch.bad.chat.internal;

import com.lalo.identity.events.AccountProvisioned;
import fixture.arch.bad.chat.events.MessageSent;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import org.springframework.context.event.EventListener;

class SyncListener {
    @EventListener
    void second(AccountProvisioned event) {}

    @OnMessage
    void other() {}

    @Retention(RetentionPolicy.RUNTIME)
    @EventListener(classes = MessageSent.class)
    @interface OnMessage {}
}
