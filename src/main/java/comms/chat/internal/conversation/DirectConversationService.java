package comms.chat.internal.conversation;

import comms.chat.events.*;
import comms.chat.internal.ChatErrorCode;
import comms.chat.internal.store.*;
import comms.organizations.MemberDirectory;
import comms.shared.*;
import java.util.List;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;

@Service
public class DirectConversationService {
    public record Opened(boolean created, ConversationView conversation) {}

    private final ConversationPeople people;
    private final WorkspaceScope scope;
    private final ChatWriteAccess writeAccess;
    private final ConversationRepository conversations;
    private final ConversationMemberRepository members;
    private final MemberDirectory directory;
    private final UuidV7 ids;
    private final ApplicationEventPublisher events;

    DirectConversationService(
            ConversationPeople people,
            WorkspaceScope scope,
            ChatWriteAccess writeAccess,
            ConversationRepository conversations,
            ConversationMemberRepository members,
            MemberDirectory directory,
            UuidV7 ids,
            ApplicationEventPublisher events) {
        this.people = people;
        this.scope = scope;
        this.writeAccess = writeAccess;
        this.conversations = conversations;
        this.members = members;
        this.directory = directory;
        this.ids = ids;
        this.events = events;
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Opened openDirect(WorkspaceId workspace, UserId caller, UserId other) {
        scope.enter(workspace);
        if (caller.equals(other))
            throw ApiException.validation(List.of(new FieldViolation("userId", "SELF", "Choose another person.")));
        writeAccess.lockAndCheck(workspace, caller);
        var existing = conversations.findDirect(workspace, caller, other);
        if (existing.isPresent()) return opened(workspace, false, existing.get());
        if (!directory.isActiveMember(workspace, other)) throw new ApiException(ChatErrorCode.NOT_ACTIVE_MEMBERS);
        var id = new ConversationId(ids.generateId());
        if (conversations.insertDirect(workspace, id, caller, other)) {
            members.insertDirectPair(workspace, id, caller, other);
            var view = conversations.view(workspace, id, caller).orElseThrow();
            events.publishEvent(new ConversationCreated(
                    id,
                    workspace,
                    ConversationKind.DIRECT,
                    null,
                    caller,
                    members.activeIds(workspace, id),
                    null,
                    view.createdAt()));
            return opened(workspace, true, view);
        }
        return opened(
                workspace,
                false,
                Visibility.orNotFound(
                        conversations.findDirect(workspace, caller, other), ChatErrorCode.CONVERSATION_NOT_FOUND));
    }

    private Opened opened(WorkspaceId workspace, boolean created, ConversationView view) {
        return new Opened(created, people.attach(workspace, view));
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public ConversationView get(WorkspaceId workspace, UserId caller, ConversationId id) {
        scope.enter(workspace);
        return people.attach(
                workspace,
                Visibility.orNotFound(conversations.view(workspace, id, caller), ChatErrorCode.CONVERSATION_NOT_FOUND));
    }
}
