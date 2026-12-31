package comms.search.internal.indexing;

import comms.organizations.events.MemberJoined;
import comms.organizations.events.MemberNamesChanged;
import comms.organizations.events.MemberRemoved;
import comms.organizations.events.MemberRoleChanged;
import comms.organizations.events.OrganizationDeleted;
import comms.organizations.events.UserProfileChanged;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnBooleanProperty(name = "comms.search.indexing.enabled", matchIfMissing = true)
class MemberIndexListener {
    private final Indexer indexer;

    MemberIndexListener(Indexer indexer) {
        this.indexer = indexer;
    }

    @Async("listenerExecutor")
    @ApplicationModuleListener(id = "search.member-joined")
    void joined(MemberJoined event) {
        indexer.member(event.workspaceId(), event.userId());
    }

    @Async("listenerExecutor")
    @ApplicationModuleListener(id = "search.member-role-changed")
    void roleChanged(MemberRoleChanged event) {
        indexer.member(event.workspaceId(), event.userId());
    }

    @Async("listenerExecutor")
    @ApplicationModuleListener(id = "search.member-names-changed")
    void namesChanged(MemberNamesChanged event) {
        indexer.member(event.workspaceId(), event.userId());
    }

    /** A rejoin that already happened keeps the document: the current state wins. */
    @Async("listenerExecutor")
    @ApplicationModuleListener(id = "search.member-removed")
    void removed(MemberRemoved event) {
        indexer.member(event.workspaceId(), event.userId());
    }

    @Async("listenerExecutor")
    @ApplicationModuleListener(id = "search.profile-changed")
    void profileChanged(UserProfileChanged event) {
        indexer.profile(event.userId());
    }

    @Async("listenerExecutor")
    @ApplicationModuleListener(id = "search.organization-deleted")
    void organizationDeleted(OrganizationDeleted event) {
        indexer.purge(event.workspaceId());
    }
}
