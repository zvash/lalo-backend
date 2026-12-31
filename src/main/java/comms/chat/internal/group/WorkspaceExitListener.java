package comms.chat.internal.group;

import comms.chat.internal.store.*;
import comms.organizations.events.MemberRemoved;
import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.*;

@Component
class WorkspaceExitListener {
    private final WorkspaceExits exits;

    WorkspaceExitListener(WorkspaceExits exits) {
        this.exits = exits;
    }

    /** REMOVED, LEFT and ACCOUNT_DELETED alike (TRD 8.8 step 5). DMs never change (CHT-12). */
    @Async("listenerExecutor")
    @ApplicationModuleListener(id = "chat.workspace-exit")
    void on(MemberRemoved event) {
        exits.run(event);
    }
}
