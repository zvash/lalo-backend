package fixture.chat;

import comms.chat.events.*;
import comms.chat.events.ConversationCreated;
import comms.shared.WorkspaceId;
import java.util.*;
import java.util.concurrent.ConcurrentLinkedQueue;
import org.springframework.context.event.EventListener;
import org.springframework.transaction.support.*;

public class ChatEventRecorder {
    private final ConcurrentLinkedQueue<ConversationCreated> events = new ConcurrentLinkedQueue<>();

    private final ConcurrentLinkedQueue<MessagePosted> messages = new ConcurrentLinkedQueue<>();

    private final ConcurrentLinkedQueue<ConversationRead> reads = new ConcurrentLinkedQueue<>();

    @EventListener
    public void read(ConversationRead e) {
        recordAfterCommit(reads, e);
    }

    public List<ConversationRead> reads(UUID id) {
        return reads.stream().filter(e -> e.conversationId().value().equals(id)).toList();
    }

    @EventListener
    public void posted(MessagePosted e) {
        recordAfterCommit(messages, e);
    }

    private <T> void recordAfterCommit(ConcurrentLinkedQueue<T> messages, T event) {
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
        recordAfterCommit(events, event);
    }

    public long count(WorkspaceId org) {
        return events.stream().filter(e -> e.workspaceId().equals(org)).count();
    }

    private final ConcurrentLinkedQueue<MessageEdited> edits = new ConcurrentLinkedQueue<>();

    @EventListener
    public void edited(MessageEdited e) {
        recordAfterCommit(edits, e);
    }

    public List<MessageEdited> edits(UUID id) {
        return edits.stream().filter(e -> e.conversationId().value().equals(id)).toList();
    }

    private final ConcurrentLinkedQueue<MessageDeleted> deletes = new ConcurrentLinkedQueue<>();

    @EventListener
    public void deleted(MessageDeleted e) {
        recordAfterCommit(deletes, e);
    }

    public List<MessageDeleted> deletes(UUID id) {
        return deletes.stream()
                .filter(e -> e.conversationId().value().equals(id))
                .toList();
    }

    private final ConcurrentLinkedQueue<GroupMembersRemoved> departures = new ConcurrentLinkedQueue<>();

    @EventListener
    public void removed(GroupMembersRemoved e) {
        recordAfterCommit(departures, e);
    }

    public List<GroupMembersRemoved> departures(UUID id) {
        return departures.stream()
                .filter(e -> e.conversationId().value().equals(id))
                .toList();
    }

    private final ConcurrentLinkedQueue<GroupMembersAdded> additions = new ConcurrentLinkedQueue<>();

    @EventListener
    public void added(GroupMembersAdded e) {
        recordAfterCommit(additions, e);
    }

    public List<GroupMembersAdded> additions(UUID id) {
        return additions.stream()
                .filter(e -> e.conversationId().value().equals(id))
                .toList();
    }

    private final ConcurrentLinkedQueue<GroupUpdated> renames = new ConcurrentLinkedQueue<>();

    @EventListener
    public void renamed(GroupUpdated e) {
        recordAfterCommit(renames, e);
    }

    public List<GroupUpdated> renames(UUID id) {
        return renames.stream()
                .filter(e -> e.conversationId().value().equals(id))
                .toList();
    }

    public List<ConversationCreated> creations(UUID id) {
        return events.stream()
                .filter(e -> e.conversationId().value().equals(id))
                .toList();
    }
}
