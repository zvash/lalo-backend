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
    private final WorkspaceScope scope;
    private final ConversationLock lock;
    private final ChatWriteAccess writeAccess;
    private final ConversationMemberRepository members;
    private final ApplicationEventPublisher events;
    private final ConversationRepository conversations;
    private final ConversationPeople people;

    ReadStateService(
            WorkspaceScope scope,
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
    public ConversationView markRead(WorkspaceId workspace, UserId caller, ConversationId id, long requested) {
        scope.enter(workspace);
        Visibility.orNotFound(lock.lock(workspace, id), CONVERSATION_NOT_FOUND);
        writeAccess.lockAndCheck(workspace, caller);
        if (!members.isParticipant(workspace, caller, id)) throw new ApiException(CONVERSATION_NOT_FOUND);
        members.advanceRead(workspace, id, caller, requested)
                .ifPresent(seq -> events.publishEvent(new ConversationRead(id, workspace, caller, seq))); // Q6 e
        var view = Visibility.orNotFound(conversations.view(workspace, id, caller), CONVERSATION_NOT_FOUND);
        return people.attach(workspace, view);
    }
}
