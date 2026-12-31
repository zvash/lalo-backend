package comms.chat.internal.store;

import comms.identity.AccessPolicy;
import comms.identity.WorkspacePermission;
import comms.organizations.MemberDirectory;
import comms.shared.UserId;
import comms.shared.WorkspaceId;
import org.springframework.stereotype.Component;

@Component
public class ChatWriteAccess {
    private final WorkspaceScope scope;
    private final MemberDirectory directory;
    private final AccessPolicy access;

    private final LockTimings timings;

    ChatWriteAccess(LockTimings timings, WorkspaceScope scope, MemberDirectory directory, AccessPolicy access) {
        this.timings = timings;
        this.scope = scope;
        this.directory = directory;
        this.access = access;
    }
    /** For an existing conversation, take its lock first. Check access in a fresh statement after any wait. */
    public boolean lockOrganization(WorkspaceId workspace) {
        scope.require(workspace);
        return timings.measure("organization-share", () -> directory.lockActiveWorkspace(workspace));
    }

    public void lockAndCheck(WorkspaceId workspace, UserId caller) {
        scope.require(workspace);
        boolean locked = lockOrganization(workspace);
        access.check(caller, workspace, WorkspacePermission.CHAT_USE);
        if (!locked) throw new IllegalStateException("Missing workspace lock");
    }
}
