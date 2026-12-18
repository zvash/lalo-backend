package com.lalo.chat.internal.store;

import com.lalo.identity.AccessPolicy;
import com.lalo.identity.Permission;
import com.lalo.organizations.MemberDirectory;
import com.lalo.shared.OrgId;
import com.lalo.shared.UserId;
import org.springframework.stereotype.Component;

@Component
public class ChatWriteAccess {
    private final OrgScope scope;
    private final MemberDirectory directory;
    private final AccessPolicy access;

    private final LockTimings timings;

    ChatWriteAccess(LockTimings timings, OrgScope scope, MemberDirectory directory, AccessPolicy access) {
        this.timings = timings;
        this.scope = scope;
        this.directory = directory;
        this.access = access;
    }
    /** For an existing conversation, take its lock first. Check access in a fresh statement after any wait. */
    public boolean lockOrganization(OrgId org) {
        scope.require(org);
        return timings.measure("organization-share", () -> directory.lockActiveOrganization(org));
    }

    public void lockAndCheck(OrgId org, UserId caller) {
        scope.require(org);
        boolean locked = lockOrganization(org);
        access.check(caller, org, Permission.CHAT_USE);
        if (!locked) throw new IllegalStateException("Missing organization lock");
    }
}
