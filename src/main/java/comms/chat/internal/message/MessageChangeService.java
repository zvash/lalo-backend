package comms.chat.internal.message;

import static comms.chat.internal.ChatErrorCode.*;

import comms.chat.events.*;
import comms.chat.internal.store.*;
import comms.shared.*;
import java.util.*;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;

@Service
public class MessageChangeService {
    private final WorkspaceScope scope;
    private final ConversationLock lock;
    private final ChatWriteAccess writeAccess;
    private final ConversationMemberRepository members;
    private final ApplicationEventPublisher events;
    private final Recipients recipients;
    private final MessageRepository messages;

    MessageChangeService(
            WorkspaceScope scope,
            ConversationLock lock,
            ChatWriteAccess writeAccess,
            ConversationMemberRepository members,
            ApplicationEventPublisher events,
            Recipients recipients,
            MessageRepository messages) {
        this.scope = scope;
        this.lock = lock;
        this.writeAccess = writeAccess;
        this.members = members;
        this.events = events;
        this.recipients = recipients;
        this.messages = messages;
    }

    private record Target(MessageView message, List<UserId> participants) {}
    /** Q10 a: the send order. Conversation lock, shared workspace lock and CHAT_USE, participation, then the message. */
    private Target lockOwnMessage(WorkspaceId workspace, UserId caller, ConversationId id, UUID messageId) {
        scope.enter(workspace);
        var locked = Visibility.orNotFound(lock.lock(workspace, id), CONVERSATION_NOT_FOUND);
        writeAccess.lockAndCheck(workspace, caller);
        var participants = locked.kind() == comms.chat.events.ConversationKind.GROUP
                ? members.currentIds(workspace, id)
                : members.activeIds(workspace, id);
        if (!participants.contains(caller)) throw new ApiException(CONVERSATION_NOT_FOUND);
        var message = Visibility.orNotFound(messages.find(workspace, id, messageId), MESSAGE_NOT_FOUND);
        if (message.kind() != MessageView.MessageKind.USER || !caller.value().equals(message.senderId()))
            throw new ApiException(CommonErrorCode.FORBIDDEN, "You can only change your own messages.", Map.of(), null);
        return new Target(
                message,
                locked.kind() == comms.chat.events.ConversationKind.DIRECT
                        ? recipients.of(workspace, participants, caller)
                        : participants);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public MessageView edit(WorkspaceId workspace, UserId caller, ConversationId id, UUID messageId, String text) {
        var target = lockOwnMessage(workspace, caller, id, messageId);
        if (target.message().deletedAt() != null) throw new ApiException(MESSAGE_DELETED); // Q9
        if (text.equals(target.message().body())) return target.message(); // Q7 c
        var edited = messages.edit(workspace, id, messageId, caller, text);
        events.publishEvent(new MessageEdited(
                edited.id(),
                id,
                workspace,
                edited.seq(),
                edited.version(),
                target.participants(),
                text,
                edited.editedAt())); // Q14 a
        return edited;
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public MessageView delete(WorkspaceId workspace, UserId caller, ConversationId id, UUID messageId) {
        var target = lockOwnMessage(workspace, caller, id, messageId); // the same checks as edit (Q10)
        if (target.message().deletedAt() != null) return target.message(); // Q8 c
        var deleted = messages.delete(workspace, id, messageId, caller);
        events.publishEvent(new MessageDeleted(
                deleted.id(),
                id,
                workspace,
                deleted.seq(),
                deleted.version(),
                target.participants(),
                deleted.deletedAt()));
        return deleted;
    }
}
