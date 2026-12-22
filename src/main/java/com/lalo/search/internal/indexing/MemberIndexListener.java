package com.lalo.search.internal.indexing;

import com.lalo.organizations.events.MemberJoined;
import com.lalo.organizations.events.MemberNamesChanged;
import com.lalo.organizations.events.MemberRemoved;
import com.lalo.organizations.events.MemberRoleChanged;
import com.lalo.organizations.events.OrganizationDeleted;
import com.lalo.organizations.events.UserProfileChanged;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnBooleanProperty(name = "lalo.search.indexing.enabled", matchIfMissing = true)
class MemberIndexListener {
    private final Indexer indexer;

    MemberIndexListener(Indexer indexer) {
        this.indexer = indexer;
    }

    @Async("listenerExecutor")
    @ApplicationModuleListener(id = "search.member-joined")
    void joined(MemberJoined event) {
        indexer.member(event.orgId(), event.userId());
    }

    @Async("listenerExecutor")
    @ApplicationModuleListener(id = "search.member-role-changed")
    void roleChanged(MemberRoleChanged event) {
        indexer.member(event.orgId(), event.userId());
    }

    @Async("listenerExecutor")
    @ApplicationModuleListener(id = "search.member-names-changed")
    void namesChanged(MemberNamesChanged event) {
        indexer.member(event.orgId(), event.userId());
    }

    /** A rejoin that already happened keeps the document: the current state wins. */
    @Async("listenerExecutor")
    @ApplicationModuleListener(id = "search.member-removed")
    void removed(MemberRemoved event) {
        indexer.member(event.orgId(), event.userId());
    }

    @Async("listenerExecutor")
    @ApplicationModuleListener(id = "search.profile-changed")
    void profileChanged(UserProfileChanged event) {
        indexer.profile(event.userId());
    }

    @Async("listenerExecutor")
    @ApplicationModuleListener(id = "search.organization-deleted")
    void organizationDeleted(OrganizationDeleted event) {
        indexer.purge(event.orgId());
    }
}
