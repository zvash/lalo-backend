package fixture.chat;

import com.lalo.chat.events.ConversationCreated;
import com.lalo.shared.OrgId;
import java.util.concurrent.ConcurrentLinkedQueue;
import org.springframework.context.event.EventListener;

public class ChatEventRecorder {
    private final ConcurrentLinkedQueue<ConversationCreated> events = new ConcurrentLinkedQueue<>();

    @EventListener
    public void created(ConversationCreated event) {
        events.add(event);
    }

    public long count(OrgId org) {
        return events.stream().filter(e -> e.orgId().equals(org)).count();
    }
}
