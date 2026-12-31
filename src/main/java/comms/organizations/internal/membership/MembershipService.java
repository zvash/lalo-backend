package comms.organizations.internal.membership;

import static comms.identity.AuditAction.*;
import static comms.identity.AuditTargetType.*;
import static comms.organizations.internal.OrganizationsErrorCode.*;

import comms.identity.*;
import comms.organizations.MemberName;
import comms.organizations.events.*;
import comms.organizations.internal.store.*;
import comms.shared.*;
import java.util.*;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;

/** Temporary adapter for the single-level API until PR 7. */
@Service
public class MembershipService {
    private final OrganizationRepository organizations;
    private final WorkspaceRepository workspaces;
    private final WorkspaceLock locks;
    private final MembershipRepository memberships;
    private final OrganizationMemberService members;
    private final WorkspaceService spaces;
    private final org.springframework.context.ApplicationEventPublisher events;
    private final AccessPolicy access;

    MembershipService(
            OrganizationRepository organizations,
            WorkspaceRepository workspaces,
            WorkspaceLock locks,
            MembershipRepository memberships,
            OrganizationMemberService members,
            WorkspaceService spaces,
            org.springframework.context.ApplicationEventPublisher events,
            AccessPolicy access) {
        this.organizations = organizations;
        this.workspaces = workspaces;
        this.locks = locks;
        this.memberships = memberships;
        this.members = members;
        this.spaces = spaces;
        this.events = events;
        this.access = access;
    }

    private OrgId parent(WorkspaceId ws, UserId caller, WorkspacePermission permission) {
        var org = workspaces.parent(ws).orElseThrow(() -> new ApiException(WORKSPACE_NOT_FOUND));
        organizations.lock(org).orElseThrow(() -> new ApiException(WORKSPACE_NOT_FOUND));
        access.check(caller, ws, permission);
        return org;
    }

    @Transactional
    public MemberView changeRole(UserId caller, WorkspaceId ws, UserId target, MemberRole next) {
        var org = parent(ws, caller, WorkspacePermission.ROLE_CHANGE);
        memberships.activeRole(ws, target).orElseThrow(() -> new ApiException(MEMBER_NOT_FOUND));
        members.changeRole(caller, org, target, next);
        return memberships.view(ws, target);
    }

    @Transactional
    public void remove(UserId caller, WorkspaceId ws, UserId target) {
        var org = parent(ws, caller, WorkspacePermission.MEMBER_REMOVE);
        memberships.activeRole(ws, target).orElseThrow(() -> new ApiException(MEMBER_NOT_FOUND));
        members.remove(caller, org, target);
    }

    @Transactional
    public void leave(UserId caller, WorkspaceId ws) {
        members.leave(caller, parent(ws, caller, WorkspacePermission.WORKSPACE_LEAVE));
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public boolean join(OrgId org, UserId user, MemberRole role) {
        return join(org, user, role, null);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public boolean join(OrgId org, UserId user, MemberRole role, @Nullable String wanted) {
        organizations.lock(org).orElseThrow();
        var ws = workspaces.first(org);
        locks.lock(ws).orElseThrow();
        members.activate(org, user, role);
        if (!spaces.activate(org, ws, user, role, wanted)) return false;
        events.publishEvent(new MemberJoined(ws, user, role));
        return true;
    }

    public MemberName updateOwnNames(UserId caller, WorkspaceId ws, NameChanges changes) {
        return spaces.updateOwnNames(caller, ws, changes);
    }
}
