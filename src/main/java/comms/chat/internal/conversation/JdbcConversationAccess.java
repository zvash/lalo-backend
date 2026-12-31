package comms.chat.internal.conversation;

import comms.chat.ConversationAccess;
import comms.chat.internal.store.ConversationMemberRepository;
import comms.chat.internal.store.WorkspaceScope;
import comms.shared.ConversationId;
import comms.shared.UserId;
import comms.shared.WorkspaceId;
import java.util.List;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
@Transactional(readOnly = true, isolation = org.springframework.transaction.annotation.Isolation.REPEATABLE_READ)
class JdbcConversationAccess implements ConversationAccess {
    private final WorkspaceScope scope;
    private final ConversationMemberRepository members;

    JdbcConversationAccess(WorkspaceScope scope, ConversationMemberRepository members) {
        this.scope = scope;
        this.members = members;
    }

    @Override
    public List<ConversationId> activeConversationIds(WorkspaceId workspace, UserId user) {
        scope.enter(workspace);
        return members.activeConversationIds(workspace, user);
    }

    @Override
    public java.util.Optional<ConversationId> directConversationId(WorkspaceId workspace, UserId user, UserId other) {
        scope.enter(workspace);
        return members.directConversationId(workspace, user, other);
    }

    @Override
    public boolean isParticipant(WorkspaceId workspace, UserId user, ConversationId id) {
        scope.enter(workspace);
        return members.isParticipant(workspace, user, id);
    }
}
