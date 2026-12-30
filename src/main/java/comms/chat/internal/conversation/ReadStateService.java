package comms.chat.internal.conversation;

import static comms.chat.internal.ChatErrorCode.*;

import comms.chat.events.*;
import comms.chat.internal.store.*;
import comms.shared.*;
import java.util.*;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;

@Service
public class ReadStateService {
    private final OrgScope scope;
    private final ConversationLock lock;
    private final ChatWriteAccess writeAccess;
    private final ConversationMemberRepository members;
    private final ApplicationEventPublisher events;
    private final ConversationRepository conversations;
    private final ConversationPeople people;

    ReadStateService(
            OrgScope scope,
            ConversationLock lock,
            ChatWriteAccess writeAccess,
            ConversationMemberRepository members,
            ApplicationEventPublisher events,
            ConversationRepository conversations,
            ConversationPeople people) {
        this.scope = scope;
        this.lock = lock;
        this.writeAccess = writeAccess;
        this.members = members;
        this.events = events;
        this.conversations = conversations;
        this.people = people;
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public ConversationView markRead(OrgId org, UserId caller, ConversationId id, long requested) {
        scope.enter(org);
        Visibility.orNotFound(lock.lock(org, id), CONVERSATION_NOT_FOUND);
        writeAccess.lockAndCheck(org, caller);
        if (!members.isParticipant(org, caller, id)) throw new ApiException(CONVERSATION_NOT_FOUND);
        members.advanceRead(org, id, caller, requested)
                .ifPresent(seq -> events.publishEvent(new ConversationRead(id, org, caller, seq))); // Q6 e
        var view = Visibility.orNotFound(conversations.view(org, id, caller), CONVERSATION_NOT_FOUND);
        return people.attach(org, view);
    }
}
