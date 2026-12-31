package comms.organizations.internal.membership;

import static comms.identity.AuditAction.*;
import static comms.identity.AuditTargetType.USER;
import static comms.organizations.internal.OrganizationsErrorCode.MEMBER_NOT_FOUND;

import comms.identity.AccessPolicy;
import comms.identity.AuditEntry;
import comms.identity.SecurityAuditLog;
import comms.identity.WorkspacePermission;
import comms.organizations.MemberName;
import comms.organizations.events.MemberJoined;
import comms.organizations.events.MemberNamesChanged;
import comms.organizations.events.MemberRemoved;
import comms.organizations.events.MemberRole;
import comms.organizations.events.MemberRoleChanged;
import comms.organizations.events.RemovalReason;
import comms.organizations.internal.OrganizationLimits;
import comms.organizations.internal.OrganizationsErrorCode;
import comms.organizations.internal.store.MembershipRepository;
import comms.organizations.internal.store.OrganizationRepository;
import comms.shared.ApiException;
import comms.shared.OrgId;
import comms.shared.UserId;
import comms.shared.WorkspaceId;
import java.util.Map;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@EnableConfigurationProperties(OrganizationLimits.class)
@Service
public class MembershipService {
    private final OrganizationRepository organizations;
    private final comms.organizations.internal.membership.UsernameChooser chooser;
    private final MembershipRepository memberships;
    private final SecurityAuditLog audit;
    private final ApplicationEventPublisher events;
    private final AccessPolicy access;

    private final OrganizationLimits limits;

    MembershipService(
            OrganizationLimits limits,
            OrganizationRepository organizations,
            comms.organizations.internal.membership.UsernameChooser chooser,
            MembershipRepository memberships,
            SecurityAuditLog audit,
            ApplicationEventPublisher events,
            AccessPolicy access) {
        this.organizations = organizations;
        this.chooser = chooser;
        this.memberships = memberships;
        this.audit = audit;
        this.events = events;
        this.access = access;
        this.limits = limits;
    }

    @Transactional
    public MemberView changeRole(UserId caller, OrgId org, UserId target, MemberRole next) {
        lockAndCheck(org, caller, WorkspacePermission.ROLE_CHANGE);
        var row = memberships.findActive(org, target).orElseThrow(() -> new ApiException(MEMBER_NOT_FOUND));
        if (!MembershipRules.roleChange(row.role(), next, memberships.activeOwners(org)))
            return memberships.view(org, target);
        memberships.updateRole(org, target, next);
        audit.append(new AuditEntry(
                MEMBER_ROLE_CHANGED,
                org,
                caller,
                USER,
                target.value(),
                Map.of("from", row.role().name(), "to", next.name())));
        events.publishEvent(new MemberRoleChanged(new WorkspaceId(org.value()), target, row.role(), next));
        return memberships.view(org, target);
    }

    @Transactional
    public void remove(UserId caller, OrgId org, UserId target) {
        lockAndCheck(org, caller, WorkspacePermission.MEMBER_REMOVE);
        var row = memberships.findActive(org, target).orElseThrow(() -> new ApiException(MEMBER_NOT_FOUND));
        MembershipRules.rejectSelfRemoval(caller, target);
        if (row.role() != MemberRole.MEMBER)
            access.check(caller, new WorkspaceId(org.value()), WorkspacePermission.ADMIN_REMOVE); // 403 for an Admin
        MembershipRules.requireRemainingOwner(row.role(), memberships.activeOwners(org));
        memberships.end(org, target, MemberStatus.REMOVED, caller);
        audit.append(new AuditEntry(MEMBER_REMOVED, org, caller, USER, target.value(), Map.of()));
        events.publishEvent(new MemberRemoved(new WorkspaceId(org.value()), target, RemovalReason.REMOVED));
    }

    @Transactional
    public void leave(UserId caller, OrgId org) {
        lockAndCheck(org, caller, WorkspacePermission.WORKSPACE_LEAVE);
        var row = memberships.findActive(org, caller).orElseThrow(IllegalStateException::new);
        MembershipRules.requireRemainingOwner(row.role(), memberships.activeOwners(org));
        memberships.end(org, caller, MemberStatus.LEFT, caller);
        audit.append(new AuditEntry(MEMBER_LEFT, org, caller, USER, caller.value(), Map.of()));
        events.publishEvent(new MemberRemoved(new WorkspaceId(org.value()), caller, RemovalReason.LEFT));
    }

    private void lockAndCheck(OrgId org, UserId caller, WorkspacePermission permission) {
        var locked = organizations.lock(org);
        access.check(caller, new WorkspaceId(org.value()), permission);
        locked.orElseThrow(IllegalStateException::new);
    }

    /** Invitation acceptance and direct add must first lock the organization and recheck authority in this transaction. */
    @Transactional(propagation = Propagation.MANDATORY)
    public boolean join(OrgId org, UserId user, MemberRole role) {
        return join(org, user, role, null);
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public boolean join(OrgId org, UserId user, MemberRole role, @org.jspecify.annotations.Nullable String requested) {
        organizations.lock(org).orElseThrow(IllegalStateException::new);
        if (memberships.findActive(org, user).isPresent()) return false; // milestone 9 decides the response
        if (memberships.activeCount(org) >= limits.maxMembers())
            throw new ApiException(OrganizationsErrorCode.MEMBER_LIMIT_REACHED);
        var stored = memberships.storedNames(org, user);
        String username = requested != null || stored.isEmpty()
                ? chooser.choose(org, user, requested)
                : stored.get().username();
        memberships.upsertActive(org, user, role, username); // reuses an ended row: new joined_at, clears ended_*
        events.publishEvent(new MemberJoined(new WorkspaceId(org.value()), user, role));
        return true;
    }

    @Transactional
    public MemberName updateOwnNames(UserId caller, OrgId org, NameChanges changes) {
        lockAndCheck(org, caller, WorkspacePermission.OWN_NAMES_UPDATE); // §8.8 lock, then a fresh check
        var current = memberships.storedNames(org, caller).orElseThrow(); // active row
        var next = changes.applyTo(current);
        if (next.equals(current)) return current; // no write, event or audit
        boolean renamed = !next.username().equals(current.username());
        if (renamed && memberships.usernameTaken(org, next.username(), caller))
            throw new ApiException(OrganizationsErrorCode.USERNAME_TAKEN);
        memberships.updateNames(org, caller, next);
        if (renamed) audit.append(new AuditEntry(MEMBER_USERNAME_CHANGED, org, caller, USER, caller.value(), Map.of()));
        events.publishEvent(new MemberNamesChanged(new WorkspaceId(org.value()), caller));
        return next;
    }
}
