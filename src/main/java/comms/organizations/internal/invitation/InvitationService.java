package comms.organizations.internal.invitation;

import comms.identity.*;
import comms.organizations.events.*;
import comms.organizations.internal.*;
import comms.organizations.internal.membership.*;
import comms.organizations.internal.organization.OrganizationView;
import comms.organizations.internal.store.*;
import comms.shared.*;
import java.time.*;
import java.util.*;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class InvitationService {
    private final OrganizationRepository organizations;
    private final InvitationRepository invitations;
    private final AccessPolicy access;
    private final SecurityAuditLog audit;
    private final UuidV7 ids;
    private final ApplicationEventPublisher events;

    private final OrganizationLimits limits;
    private final MembershipRepository membersRepo;

    private final WorkspaceService spaces;
    private final OrganizationMemberService members;
    private final WorkspaceRepository workspaces;
    private final WorkspaceLock locks;

    InvitationService(
            WorkspaceService spaces,
            OrganizationMemberService members,
            WorkspaceRepository workspaces,
            WorkspaceLock locks,
            OrganizationLimits limits,
            MembershipRepository membersRepo,
            OrganizationRepository organizations,
            InvitationRepository invitations,
            AccessPolicy access,
            SecurityAuditLog audit,
            UuidV7 ids,
            ApplicationEventPublisher events) {
        this.spaces = spaces;
        this.members = members;
        this.workspaces = workspaces;
        this.locks = locks;
        this.limits = limits;
        this.membersRepo = membersRepo;
        this.organizations = organizations;
        this.invitations = invitations;
        this.access = access;
        this.audit = audit;
        this.ids = ids;
        this.events = events;
    }

    @Transactional
    public OrganizationView accept(CurrentUser me, String token, @org.jspecify.annotations.Nullable String username) {
        var hash = InvitationRules.hash(token);
        var match = invitations.findByTokenHash(hash).orElseThrow(InvitationRules::notFound);
        var org = match.orgId();
        organizations.lock(org).orElseThrow(InvitationRules::notFound);
        if (!invitations.lock(org, match.id())) throw InvitationRules.notFound();
        var active = locks.offered(org, match.id());
        var row = invitations.recheck(org, hash, me.email()).orElseThrow(InvitationRules::notFound);
        if (row.status() == InvitationStatus.ACCEPTED && me.userId().value().equals(row.acceptedBy()))
            return organizations
                    .view(org, me.userId())
                    .orElseThrow(() -> new ApiException(OrganizationsErrorCode.INVITATION_ALREADY_USED));
        InvitationRules.requirePending(row);
        if (!row.sameEmail())
            throw new ApiException(
                    OrganizationsErrorCode.INVITATION_EMAIL_MISMATCH,
                    "Sign in with the email address that got the invitation.",
                    Map.of(),
                    null);
        if (active.isEmpty()) throw new ApiException(OrganizationsErrorCode.INVITATION_EXPIRED);
        if (username != null) Usernames.require(username);
        members.activate(org, me.userId(), MemberRole.valueOf(row.role().name()));
        var joined = new ArrayList<MemberJoined>();
        for (var offer : active) {
            var role = MemberRole.valueOf(offer.role().name());
            if (spaces.activate(org, offer.workspaceId(), me.userId(), role, username))
                joined.add(new MemberJoined(offer.workspaceId(), me.userId(), role));
        }
        invitations.markAccepted(org, row.id(), me.userId());
        audit.append(new AuditEntry(
                AuditAction.INVITATION_ACCEPTED,
                org,
                me.userId(),
                AuditTargetType.INVITATION,
                row.id(),
                Map.of("role", row.role().name())));
        joined.forEach(events::publishEvent);
        return organizations.view(org, me.userId()).orElseThrow();
    }

    @Transactional
    public List<InviteItem> invite(UserId caller, OrgId org, List<String> raw, InvitationRole role) {
        return invite(caller, org, raw, role, null);
    }

    @Transactional
    public List<InviteItem> invite(
            UserId caller,
            OrgId org,
            List<String> raw,
            InvitationRole role,
            @org.jspecify.annotations.Nullable List<WorkspaceOffer> requested) {
        var addresses = InvitationAddresses.normalize(raw);
        var locked = organizations.lock(org);
        access.check(caller, org, OrgPermission.MEMBER_INVITE);
        locked.orElseThrow();
        if (role == InvitationRole.ADMIN) access.check(caller, org, OrgPermission.ADMIN_INVITE);
        var targets = targets(org, role, requested);
        if (membersRepo.activeCount(org) >= limits.maxMembers() && invitations.includesNewMember(org, addresses))
            throw new ApiException(OrganizationsErrorCode.MEMBER_LIMIT_REACHED);
        var members = invitations.activeMemberAddresses(org, addresses, targets);
        var at = invitations.databaseTime(org);
        var offers = invitations.livePending(org, addresses, at);
        var fresh = addresses.stream()
                .filter(a -> !members.contains(a) && !offers.containsKey(a))
                .toList();
        if (!fresh.isEmpty()) {
            int remaining = limits.maxInvitationsPerDay() - fresh.size();
            if (remaining < 0) throw new ApiException(OrganizationsErrorCode.INVITATION_BATCH_TOO_LARGE);
            invitations.quotaOpens(org, at, remaining).ifPresent(until -> {
                throw ApiException.rateLimited(Duration.between(at, until));
            });
        }
        invitations.expireStalePending(org, fresh, at);
        var created = new ArrayList<InvitationCreated>();
        for (var address : fresh) {
            var id = ids.generateId();
            offers.put(address, invitations.insert(id, org, address, role, caller, at));
            invitations.offer(org, id, targets);
            audit.append(new AuditEntry(
                    AuditAction.INVITATION_CREATED,
                    org,
                    caller,
                    AuditTargetType.INVITATION,
                    id,
                    Map.of("role", role.name())));
            created.add(new InvitationCreated(id, org, caller));
        }
        created.forEach(events::publishEvent);
        return addresses.stream()
                .map(a -> members.contains(a)
                        ? new InviteItem(a, InviteItem.Result.ALREADY_MEMBER, null, null)
                        : offers.get(a))
                .toList();
    }

    private List<WorkspaceOffer> targets(
            OrgId org, InvitationRole role, @org.jspecify.annotations.Nullable List<WorkspaceOffer> requested) {
        if (requested == null) return List.of(new WorkspaceOffer(workspaces.first(org), role));
        if (requested.isEmpty())
            throw ApiException.validation(
                    List.of(new FieldViolation("workspaces", "SIZE", "Choose at least one workspace.")));
        var unique = new LinkedHashMap<WorkspaceId, WorkspaceOffer>();
        var errors = new ArrayList<FieldViolation>();
        for (int n = 0; n < requested.size(); n++) {
            var item = requested.get(n);
            if (!workspaces.parent(item.workspaceId()).filter(org::equals).isPresent()) {
                errors.add(new FieldViolation(
                        "workspaces[" + n + "].workspaceId",
                        "WORKSPACE_NOT_FOUND",
                        "Choose an active workspace in this organization."));
            }
            unique.putIfAbsent(item.workspaceId(), item);
        }
        if (!errors.isEmpty())
            throw new ApiException(OrganizationsErrorCode.WORKSPACE_NOT_FOUND, null, Map.of("errors", errors), null);
        return List.copyOf(unique.values());
    }

    private StoredInvitation lockManaged(UserId caller, OrgId org, UUID id) {
        var locked = organizations.lock(org);
        access.check(caller, org, OrgPermission.INVITATION_MANAGE);
        locked.orElseThrow();
        if (!invitations.lock(org, id)) throw InvitationRules.notFound();
        return invitations.stored(org, id).orElseThrow(InvitationRules::notFound);
    }

    @Transactional
    public InvitationView resend(UserId caller, OrgId org, UUID id) {
        var row = lockManaged(caller, org, id);
        if (row.role() == InvitationRole.ADMIN) access.check(caller, org, OrgPermission.ADMIN_INVITE);
        var at = invitations.databaseTime(org);
        InvitationRules.requireResendable(row, at);
        var view = invitations.restart(org, id, at);
        audit.append(new AuditEntry(
                AuditAction.INVITATION_RESENT,
                org,
                caller,
                AuditTargetType.INVITATION,
                id,
                Map.of("role", row.role().name())));
        events.publishEvent(new InvitationResent(id, org, caller, row.sendNumber() + 1));
        return view;
    }

    @Transactional
    public void revoke(UserId caller, OrgId org, UUID id) {
        var row = lockManaged(caller, org, id);
        switch (row.status()) {
            case REVOKED, EXPIRED -> {
                return;
            }
            case ACCEPTED -> throw new ApiException(OrganizationsErrorCode.INVITATION_NOT_PENDING);
            case PENDING -> {}
        }
        invitations.revoke(org, id);
        audit.append(new AuditEntry(
                AuditAction.INVITATION_REVOKED,
                org,
                caller,
                AuditTargetType.INVITATION,
                id,
                Map.of("role", row.role().name())));
        events.publishEvent(new InvitationRevoked(id, org, caller));
    }
}
