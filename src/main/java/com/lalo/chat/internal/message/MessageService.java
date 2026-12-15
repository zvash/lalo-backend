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

@Service
public class MessageService {
    public record Sent(boolean created, MessageView message) {}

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
            OrgScope scope,
            ConversationLock lock,
            ChatWriteAccess writeAccess,
            ConversationRepository conversations,
            ConversationMemberRepository members,
            MessageRepository messages,
            MemberDirectory directory,
            UuidV7 ids,
            ApplicationEventPublisher events) {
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
        var locked = Visibility.orNotFound(lock.lock(org, id), CONVERSATION_NOT_FOUND);
        writeAccess.lockAndCheck(org, sender);
        var participants = members.activeIds(org, id);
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
        } else {
            participants = activeInOrganization(org, participants);
            if (!participants.contains(sender)) throw new ApiException(CONVERSATION_NOT_FOUND);
        }
        var next = conversations.allocate(org, id);
        var row = messages.insertUser(org, id, ids.generateId(), next, sender, clientMessageId, text);
        members.markOwnMessageRead(org, id, sender, next.seq());
        events.publishEvent(new MessagePosted(
                row.id(), id, org, row.seq(), row.version(), sender, participants, text, row.createdAt()));
        return new Sent(true, row);
    }

    private List<UserId> activeInOrganization(OrgId org, List<UserId> participants) {
        var result = new ArrayList<UserId>();
        for (int i = 0; i < participants.size(); i += MemberDirectory.MAX_IDS) {
            var batch = participants.subList(i, Math.min(i + MemberDirectory.MAX_IDS, participants.size()));
            var active = directory.activeMembers(org, batch);
            batch.stream().filter(active::contains).forEach(result::add);
        }
        return result;
    }
}
