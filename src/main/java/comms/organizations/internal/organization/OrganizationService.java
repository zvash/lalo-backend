package comms.organizations.internal.organization;

import comms.identity.AccessPolicy;
import comms.identity.AuditAction;
import comms.identity.AuditEntry;
import comms.identity.AuditTargetType;
import comms.identity.OrgPermission;
import comms.identity.SecurityAuditLog;
import comms.organizations.events.MemberJoined;
import comms.organizations.events.MemberRole;
import comms.organizations.events.OrganizationCreated;
import comms.organizations.internal.OrganizationsErrorCode;
import comms.organizations.internal.store.MembershipRepository;
import comms.organizations.internal.store.OrganizationRepository;
import comms.shared.ApiException;
import comms.shared.OrgId;
import comms.shared.UserId;
import comms.shared.UuidV7;
import comms.shared.WorkspaceId;
import java.util.Map;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class OrganizationService {
    private final OrganizationRepository organizations;
    private final comms.organizations.internal.membership.UsernameChooser chooser;
    private final MembershipRepository memberships;
    private final SecurityAuditLog audit;
    private final ApplicationEventPublisher events;
    private final UuidV7 ids;
    private final AccessPolicy access;

    OrganizationService(
            OrganizationRepository organizations,
            comms.organizations.internal.membership.UsernameChooser chooser,
            MembershipRepository memberships,
            SecurityAuditLog audit,
            ApplicationEventPublisher events,
            UuidV7 ids,
            AccessPolicy access) {
        this.organizations = organizations;
        this.chooser = chooser;
        this.memberships = memberships;
        this.audit = audit;
        this.events = events;
        this.ids = ids;
        this.access = access;
    }

    @Transactional
    public OrganizationView create(UserId creator, NewOrganization request) {
        var id = new OrgId(ids.generateId());
        if (!organizations.insert(id, request, creator)) throw new ApiException(OrganizationsErrorCode.SLUG_TAKEN);
        memberships.insertActive(id, creator, MemberRole.OWNER, chooser.choose(id, creator, request.username()));
        audit.append(new AuditEntry(
                AuditAction.ORGANIZATION_CREATED, id, creator, AuditTargetType.ORGANIZATION, id.value(), Map.of()));
        events.publishEvent(new OrganizationCreated(id, creator));
        events.publishEvent(new MemberJoined(new WorkspaceId(id.value()), creator, MemberRole.OWNER));
        return organizations.view(id, creator).orElseThrow();
    }

    public OrganizationView get(UserId caller, OrgId org) {
        return organizations.view(org, caller).orElseThrow(() -> {
            access.check(caller, org, OrgPermission.ORG_READ);
            return new IllegalStateException();
        });
    }

    @Transactional
    public OrganizationView update(UserId caller, OrgId org, OrganizationChanges changes) {
        var locked = organizations.lock(org);
        access.check(caller, org, OrgPermission.ORG_UPDATE); // the caller may have been demoted
        var current = locked.orElseThrow(IllegalStateException::new);
        boolean slugChange = changes.slug() != null && !changes.slug().equals(current.slug());
        if (slugChange) access.check(caller, org, OrgPermission.ORG_UPDATE_SLUG); // 403 FORBIDDEN for an Admin
        if (!organizations.update(org, changes)) throw new ApiException(OrganizationsErrorCode.SLUG_TAKEN);
        if (slugChange)
            audit.append(new AuditEntry(
                    AuditAction.ORGANIZATION_SLUG_CHANGED,
                    org,
                    caller,
                    AuditTargetType.ORGANIZATION,
                    org.value(),
                    Map.of()));
        return organizations.view(org, caller).orElseThrow();
    }
}
