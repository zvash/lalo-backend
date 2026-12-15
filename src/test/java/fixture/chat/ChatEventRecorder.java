package fixture.chat;

import com.lalo.chat.events.ConversationCreated;
import com.lalo.chat.events.MessagePosted;
import com.lalo.shared.OrgId;
import java.util.*;
import java.util.concurrent.ConcurrentLinkedQueue;
import org.springframework.context.event.EventListener;
import org.springframework.transaction.support.*;

public class ChatEventRecorder {
    private final ConcurrentLinkedQueue<ConversationCreated> events = new ConcurrentLinkedQueue<>();

    private final ConcurrentLinkedQueue<MessagePosted> messages = new ConcurrentLinkedQueue<>();

    @EventListener
    public void posted(MessagePosted event) {
        // Avoid a Modulith registry write on the committing thread while the pool is full.
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                messages.add(event);
            }
        });
    }

    public List<MessagePosted> posted(UUID id) {
        return messages.stream()
                .filter(e -> e.conversationId().value().equals(id))
                .toList();
    }

    @EventListener
    public void created(ConversationCreated event) {
        events.add(event);
    }

    public long count(OrgId org) {
        return events.stream().filter(e -> e.orgId().equals(org)).count();
    }
}
