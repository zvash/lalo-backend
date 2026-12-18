package com.lalo.chat.internal.message;

import static com.lalo.chat.internal.ChatErrorCode.*;

import com.lalo.chat.events.*;
import com.lalo.chat.internal.store.*;
import com.lalo.organizations.MemberDirectory;
import com.lalo.shared.*;
import java.util.*;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@Service
public class MessageService {
    public record Sent(boolean created, MessageView message) {}

    private final io.micrometer.core.instrument.MeterRegistry meters;
    private final OrgScope scope;
    private final ConversationLock lock;
    private final ChatWriteAccess writeAccess;
    private final ConversationRepository conversations;
    private final ConversationMemberRepository members;
    private final MessageRepository messages;
    private final MemberDirectory directory;
    private final UuidV7 ids;
    private final ApplicationEventPublisher events;

    MessageService(
            io.micrometer.core.instrument.MeterRegistry meters,
            OrgScope scope,
            ConversationLock lock,
            ChatWriteAccess writeAccess,
            ConversationRepository conversations,
            ConversationMemberRepository members,
            MessageRepository messages,
            MemberDirectory directory,
            UuidV7 ids,
            ApplicationEventPublisher events) {
        this.meters = meters;
        this.scope = scope;
        this.lock = lock;
        this.writeAccess = writeAccess;
        this.conversations = conversations;
        this.members = members;
        this.messages = messages;
        this.directory = directory;
        this.ids = ids;
        this.events = events;
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Sent send(OrgId org, UserId sender, ConversationId id, UUID clientMessageId, String text) {
        scope.enter(org);
        long start = System.nanoTime();
        TransactionSynchronizationManager.registerSynchronization(
                new org.springframework.transaction.support.TransactionSynchronization() {
                    @Override
                    public void afterCommit() {
                        meters.timer("lalo.message.send")
                                .record(System.nanoTime() - start, java.util.concurrent.TimeUnit.NANOSECONDS);
                    }
                });
        var locked = Visibility.orNotFound(lock.lock(org, id), CONVERSATION_NOT_FOUND);
        writeAccess.lockAndCheck(org, sender);
        var participants =
                locked.kind() == ConversationKind.GROUP ? members.currentIds(org, id) : members.activeIds(org, id);
        if (!participants.contains(sender)) throw new ApiException(CONVERSATION_NOT_FOUND);

        // A peer's exit blocks new messages but leaves earlier sends visible.
        var stored = messages.findSent(org, id, sender, clientMessageId);
        if (stored.isPresent()) return new Sent(false, stored.get());

        if (locked.kind() == ConversationKind.DIRECT) {
            if (participants.size() != 2 || participants.getFirst().equals(participants.getLast()))
                throw new IllegalStateException("Expected two DM participants");
            var other = participants.getFirst().equals(sender) ? participants.getLast() : participants.getFirst();
            if (!directory.isActiveMember(org, other))
                throw new ApiException(PARTICIPANT_NOT_ACTIVE, "You can still read your messages.", Map.of(), null);
        }
        var next = conversations.allocate(org, id);
        var row = messages.insertUser(org, id, ids.generateId(), next, sender, clientMessageId, text);
        members.markOwnMessageRead(org, id, sender, next.seq());
        events.publishEvent(new MessagePosted(
                row.id(), id, org, row.seq(), row.version(), sender, participants, text, row.createdAt()));
        return new Sent(true, row);
    }
}
