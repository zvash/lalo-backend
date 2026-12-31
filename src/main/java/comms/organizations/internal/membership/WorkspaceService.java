package comms.organizations.internal.membership;

import static comms.identity.AuditAction.*;
import static comms.identity.AuditTargetType.*;
import static comms.organizations.internal.OrganizationsErrorCode.*;

import comms.identity.*;
import comms.organizations.MemberName;
import comms.organizations.events.*;
import comms.organizations.internal.OrganizationLimits;
import comms.organizations.internal.store.*;
import comms.shared.*;
import java.util.*;
import org.jspecify.annotations.Nullable;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;

@Service
public class WorkspaceService {
    private final OrganizationRepository organizations;
    private final WorkspaceRepository workspaces;
    private final WorkspaceLock locks;
    private final MembershipRepository memberships;
    private final SecurityAuditLog audit;
    private final ApplicationEventPublisher events;
    private final AccessPolicy access;
    private final OrganizationLimits limits;
    private final UuidV7 ids;
    private final UsernameChooser chooser;

    WorkspaceService(
            OrganizationRepository organizations,
            WorkspaceRepository workspaces,
            WorkspaceLock locks,
            MembershipRepository memberships,
            SecurityAuditLog audit,
            ApplicationEventPublisher events,
            AccessPolicy access,
            OrganizationLimits limits,
            UuidV7 ids,
            UsernameChooser chooser) {
        this.organizations = organizations;
        this.workspaces = workspaces;
        this.locks = locks;
        this.memberships = memberships;
        this.audit = audit;
        this.events = events;
        this.access = access;
        this.limits = limits;
        this.ids = ids;
        this.chooser = chooser;
    }

    @Transactional
    public WorkspaceId create(
            UserId caller, OrgId org, String name, @Nullable String description, @Nullable String username) {
        var locked = organizations.lock(org);
        access.check(caller, org, OrgPermission.ORG_UPDATE);
        locked.orElseThrow();
        if (workspaces.count(org) >= limits.maxWorkspaces()) throw new ApiException(WORKSPACE_LIMIT_REACHED);
        return createLocked(caller, org, name, description, username);
    }

    /** Caller holds the organization lock or created the parent in this transaction. */
    @Transactional(propagation = Propagation.MANDATORY)
    public WorkspaceId createLocked(
            UserId caller, OrgId org, String name, @Nullable String description, @Nullable String username) {
        var ws = new WorkspaceId(ids.generateId());
        name = validName(name);
        description = validDescription(description);
        String slug = comms.organizations.internal.organization.Slug.workspace(name);
        try {
            for (int n = 1;
                    !workspaces.insert(org, ws, caller, n == 1 ? slug : slug + "-" + n, name, description);
                    n++) {}
        } catch (org.springframework.dao.DuplicateKeyException failure) {
            throw duplicate(failure);
        }
        audit.append(new AuditEntry(WORKSPACE_CREATED, org, ws, caller, WORKSPACE, ws.value(), Map.of()));
        events.publishEvent(new WorkspaceCreated(ws, caller));
        activate(org, ws, caller, MemberRole.ADMIN, username);
        events.publishEvent(new MemberJoined(ws, caller, MemberRole.ADMIN));
        return ws;
    }

    private static @Nullable String validDescription(@Nullable String input) {
        String value = Text.multiLine(input);
        if (value == null || value.isBlank()) return null;
        if (value.codePointCount(0, value.length()) > 500)
            throw ApiException.validation(
                    List.of(new FieldViolation("description", "SIZE", "Use 500 characters or fewer.")));
        return value;
    }

    private static String validName(String input) {
        String name = Text.singleLine(input);
        if (name == null
                || name.isBlank()
                || name.codePointCount(0, name.length()) > 100
                || !name.matches(Text.SINGLE_LINE_PATTERN))
            throw ApiException.validation(
                    List.of(new FieldViolation("name", "INVALID_FORMAT", "Enter a workspace name.")));
        return name;
    }

    private static RuntimeException duplicate(org.springframework.dao.DuplicateKeyException e) {
        if (e.getMostSpecificCause() instanceof org.postgresql.util.PSQLException pg
                && pg.getServerErrorMessage() != null
                && "workspace_name_key".equals(pg.getServerErrorMessage().getConstraint()))
            return new ApiException(WORKSPACE_NAME_TAKEN);
        return e;
    }

    @Transactional
    public void change(UserId caller, WorkspaceId ws, String name, @Nullable String description) {
        var org = lockForManagement(ws, caller);
        name = validName(name);
        description = validDescription(description);
        var previous = workspaces.name(ws);
        try {
            workspaces.change(ws, name, description);
        } catch (org.springframework.dao.DuplicateKeyException failure) {
            throw duplicate(failure);
        }
        if (!previous.equals(name))
            audit.append(new AuditEntry(WORKSPACE_RENAMED, org, ws, caller, WORKSPACE, ws.value(), Map.of()));
    }

    // The legacy API has no dedicated permission for workspace administration yet.
    private OrgId lockForManagement(WorkspaceId ws, UserId caller) {
        var org = locks.lock(ws).orElseThrow(() -> new ApiException(WORKSPACE_NOT_FOUND));
        var row = memberships.workspace(ws, caller).orElseThrow(() -> new ApiException(WORKSPACE_NOT_FOUND));
        MembershipRules.requireManager(row);
        return org;
    }

    private OrgId check(WorkspaceId ws, UserId caller, WorkspacePermission permission) {
        var locked = locks.lock(ws);
        access.check(caller, ws, permission);
        return locked.orElseThrow();
    }

    @Transactional
    public boolean join(UserId caller, WorkspaceId ws, @Nullable String wanted) {
        var org = locks.lock(ws).orElseThrow(() -> new ApiException(WORKSPACE_NOT_FOUND));
        access.check(caller, org, OrgPermission.ORG_UPDATE);
        if (!activate(org, ws, caller, MemberRole.MEMBER, wanted)) return false;
        audit.append(new AuditEntry(WORKSPACE_JOINED_BY_ADMIN, org, ws, caller, USER, caller.value(), Map.of()));
        events.publishEvent(new MemberJoined(ws, caller, MemberRole.MEMBER));
        return true;
    }

    @Transactional
    public boolean add(UserId caller, WorkspaceId ws, UserId target, MemberRole role) {
        var org = locks.lock(ws).orElseThrow(() -> new ApiException(WORKSPACE_NOT_FOUND));
        access.check(caller, org, OrgPermission.MEMBER_ADD_DIRECT);
        if (!activate(org, ws, target, role, null)) return false;
        audit.append(new AuditEntry(MEMBER_ADDED, org, ws, caller, USER, target.value(), Map.of()));
        events.publishEvent(new MemberJoined(ws, target, role));
        return true;
    }

    /** Only for a locked or newly inserted workspace. */
    @Transactional(propagation = Propagation.MANDATORY)
    public boolean activate(OrgId org, WorkspaceId ws, UserId user, MemberRole role, @Nullable String requested) {
        MembershipRules.requireWorkspaceRole(role);
        memberships.findActive(org, user).orElseThrow(() -> new ApiException(MEMBER_NOT_FOUND));
        if (memberships.activeRole(ws, user).isPresent()) return false;
        var stored = memberships.storedNames(ws, user);
        String name = stored.map(MemberName::username).orElseGet(() -> chooser.choose(ws, user, requested));
        if (stored.isEmpty()) memberships.reserve(ws, user, name);
        memberships.activate(ws, org, user, role, name);
        return true;
    }

    @Transactional
    public void changeRole(UserId caller, WorkspaceId ws, UserId target, MemberRole next) {
        var org = lockForManagement(ws, caller);
        MembershipRules.requireWorkspaceRole(next);
        var role = memberships.activeRole(ws, target).orElseThrow(() -> new ApiException(MEMBER_NOT_FOUND));
        if (role == next) return;
        memberships.changeRole(ws, target, next);
        audit.append(new AuditEntry(
                WORKSPACE_ROLE_CHANGED,
                org,
                ws,
                caller,
                USER,
                target.value(),
                Map.of("from", role.name(), "to", next.name())));
        events.publishEvent(new MemberRoleChanged(ws, target, role, next));
    }

    @Transactional
    public void leave(UserId caller, WorkspaceId ws) {
        var org = check(ws, caller, WorkspacePermission.WORKSPACE_LEAVE);
        exit(org, ws, caller, caller, MemberStatus.LEFT);
    }

    @Transactional
    public void remove(UserId caller, WorkspaceId ws, UserId target) {
        var org = check(ws, caller, WorkspacePermission.MEMBER_REMOVE);
        MembershipRules.rejectSelfRemoval(caller, target);
        exit(org, ws, caller, target, MemberStatus.REMOVED);
    }

    private void exit(OrgId org, WorkspaceId ws, UserId actor, UserId target, MemberStatus status) {
        if (!memberships.end(ws, target, status, actor)) throw new ApiException(MEMBER_NOT_FOUND);
        boolean left = status == MemberStatus.LEFT;
        audit.append(
                new AuditEntry(left ? MEMBER_LEFT : MEMBER_REMOVED, org, ws, actor, USER, target.value(), Map.of()));
        events.publishEvent(new MemberRemoved(ws, target, left ? RemovalReason.LEFT : RemovalReason.REMOVED));
    }

    @Transactional
    public MemberName updateOwnNames(UserId caller, WorkspaceId ws, NameChanges changes) {
        var org = check(ws, caller, WorkspacePermission.OWN_NAMES_UPDATE);
        var current = memberships.storedNames(ws, caller).orElseThrow();
        var next = changes.applyTo(current);
        if (next.equals(current)) return current;
        boolean renamed = !next.username().equals(current.username());
        if (renamed) memberships.reserve(ws, caller, next.username());
        memberships.updateNames(ws, caller, next);
        if (renamed) {
            memberships.release(ws, caller, current.username());
            audit.append(new AuditEntry(MEMBER_USERNAME_CHANGED, org, ws, caller, USER, caller.value(), Map.of()));
        }
        events.publishEvent(new MemberNamesChanged(ws, caller));
        return next;
    }
}
