package comms.chat.internal.conversation;

import comms.chat.ConversationAccess;
import comms.chat.internal.store.ConversationMemberRepository;
import comms.chat.internal.store.OrgScope;
import comms.shared.ConversationId;
import comms.shared.OrgId;
import comms.shared.UserId;
import java.util.List;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
@Transactional(readOnly = true, isolation = org.springframework.transaction.annotation.Isolation.REPEATABLE_READ)
class JdbcConversationAccess implements ConversationAccess {
    private final OrgScope scope;
    private final ConversationMemberRepository members;

    JdbcConversationAccess(OrgScope scope, ConversationMemberRepository members) {
        this.scope = scope;
        this.members = members;
    }

    @Override
    public List<ConversationId> activeConversationIds(OrgId org, UserId user) {
        scope.enter(org);
        return members.activeConversationIds(org, user);
    }

    @Override
    public java.util.Optional<ConversationId> directConversationId(OrgId org, UserId user, UserId other) {
        scope.enter(org);
        return members.directConversationId(org, user, other);
    }

    @Override
    public boolean isParticipant(OrgId org, UserId user, ConversationId id) {
        scope.enter(org);
        return members.isParticipant(org, user, id);
    }
}
