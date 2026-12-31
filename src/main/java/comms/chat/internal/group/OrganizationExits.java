package comms.chat.internal.group;

import comms.chat.internal.store.*;
import comms.organizations.events.MemberRemoved;
import java.util.UUID;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.*;

@Component
public class OrganizationExits {
    private final WorkspaceScope scope;
    private final ConversationMemberRepository members;
    private final GroupService groups;

    OrganizationExits(WorkspaceScope scope, ConversationMemberRepository members, GroupService groups) {
        this.scope = scope;
        this.members = members;
        this.groups = groups;
    }

    static final int PAGE = 500;

    /** Runs in the listener transaction. Each group commits on its own and is skipped on a retry. */
    @Transactional(propagation = Propagation.MANDATORY)
    public void run(MemberRemoved event) {
        var workspace = event.workspaceId();
        scope.enter(workspace);
        UUID after = null;
        while (true) {
            var page = members.activeGroupsOf(workspace, event.userId(), after, PAGE);
            for (var id : page) groups.leaveOrganization(workspace, id, event.userId());
            if (page.size() < PAGE) return;
            after = page.getLast().value();
        }
    }
}
