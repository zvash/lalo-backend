package comms.organizations.internal.membership;

import static comms.identity.AuditAction.*;
import static comms.identity.AuditTargetType.*;
import static comms.organizations.internal.OrganizationsErrorCode.*;

import comms.identity.*;
import comms.organizations.events.*;
import comms.organizations.internal.OrganizationLimits;
import comms.organizations.internal.store.*;
import comms.shared.*;
import java.util.*;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;

@org.springframework.boot.context.properties.EnableConfigurationProperties(OrganizationLimits.class)
@Service
public class OrganizationMemberService {
    private final OrganizationRepository organizations;
    private final WorkspaceRepository workspaces;
    private final WorkspaceLock locks;
    private final MembershipRepository memberships;
    private final SecurityAuditLog audit;
    private final ApplicationEventPublisher events;
    private final AccessPolicy access;
    private final OrganizationLimits limits;

    OrganizationMemberService(
            OrganizationRepository organizations,
            WorkspaceRepository workspaces,
            WorkspaceLock locks,
            MembershipRepository memberships,
            SecurityAuditLog audit,
            ApplicationEventPublisher events,
            AccessPolicy access,
            OrganizationLimits limits) {
        this.organizations = organizations;
        this.workspaces = workspaces;
        this.locks = locks;
        this.memberships = memberships;
        this.audit = audit;
        this.events = events;
        this.access = access;
        this.limits = limits;
    }

    private MemberRole lock(OrgId org, UserId caller) {
        var locked = organizations.lock(org);
        access.check(caller, org, OrgPermission.ORG_READ);
        locked.orElseThrow();
        return active(org, caller);
    }

    private MemberRole active(OrgId org, UserId user) {
        return memberships
                .findActive(org, user)
                .orElseThrow(() -> new ApiException(MEMBER_NOT_FOUND))
                .role();
    }

    @Transactional
    public void changeRole(UserId caller, OrgId org, UserId target, MemberRole next) {
        if (lock(org, caller) != MemberRole.OWNER) throw new ApiException(CommonErrorCode.FORBIDDEN);
        var role = active(org, target);
        if (!OrganizationMemberRules.roleChange(role, next, memberships.activeOwners(org))) return;
        memberships.updateRole(org, target, next);
        audit.append(new AuditEntry(
                ORG_ROLE_CHANGED, org, caller, USER, target.value(), Map.of("from", role.name(), "to", next.name())));
    }

    @Transactional
    public void remove(UserId caller, OrgId org, UserId target) {
        var actor = lock(org, caller);
        if (actor == MemberRole.MEMBER) throw new ApiException(CommonErrorCode.FORBIDDEN);
        var role = active(org, target);
        MembershipRules.rejectSelfRemoval(caller, target);
        if (role != MemberRole.MEMBER && actor != MemberRole.OWNER) throw new ApiException(CommonErrorCode.FORBIDDEN);
        exit(org, caller, target, role, MemberStatus.REMOVED);
    }

    @Transactional
    public void leave(UserId caller, OrgId org) {
        var role = lock(org, caller);
        exit(org, caller, caller, role, MemberStatus.LEFT);
    }

    private void exit(OrgId org, UserId actor, UserId target, MemberRole role, MemberStatus status) {
        OrganizationMemberRules.requireRemainingOwner(role, memberships.activeOwners(org));
        var ids = locks.all(org);
        memberships.end(org, target, status, actor);
        boolean left = status == MemberStatus.LEFT;
        var ended = ids.stream()
                .filter(ws -> memberships.end(ws, target, status, actor))
                .toList();
        audit.append(new AuditEntry(
                left ? MEMBER_LEFT : MEMBER_REMOVED, org, null, actor, USER, target.value(), Map.of(), ended));
        var reason = left ? RemovalReason.LEFT_ORGANIZATION : RemovalReason.REMOVED_FROM_ORGANIZATION;
        ended.forEach(ws -> events.publishEvent(new MemberRemoved(ws, target, reason)));
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public void activate(OrgId org, UserId user, MemberRole role) {
        if (memberships.findActive(org, user).isPresent()) return;
        if (memberships.activeCount(org) >= limits.maxMembers()) throw new ApiException(MEMBER_LIMIT_REACHED);
        memberships.upsertActive(org, user, role);
    }
}
