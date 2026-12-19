package com.lalo.organizations.internal.organization;

import com.lalo.identity.AccessPolicy;
import com.lalo.identity.AuditAction;
import com.lalo.identity.AuditEntry;
import com.lalo.identity.AuditTargetType;
import com.lalo.identity.Permission;
import com.lalo.identity.SecurityAuditLog;
import com.lalo.organizations.events.MemberJoined;
import com.lalo.organizations.events.MemberRole;
import com.lalo.organizations.events.OrganizationCreated;
import com.lalo.organizations.internal.OrganizationsErrorCode;
import com.lalo.organizations.internal.store.MembershipRepository;
import com.lalo.organizations.internal.store.OrganizationRepository;
import com.lalo.shared.ApiException;
import com.lalo.shared.OrgId;
import com.lalo.shared.UserId;
import com.lalo.shared.UuidV7;
import java.util.Map;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class OrganizationService {
    private final OrganizationRepository organizations;
    private final com.lalo.organizations.internal.membership.UsernameChooser chooser;
    private final MembershipRepository memberships;
    private final SecurityAuditLog audit;
    private final ApplicationEventPublisher events;
    private final UuidV7 ids;
    private final AccessPolicy access;

    OrganizationService(
            OrganizationRepository organizations,
            com.lalo.organizations.internal.membership.UsernameChooser chooser,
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
        events.publishEvent(new MemberJoined(id, creator, MemberRole.OWNER));
        return organizations.view(id, creator).orElseThrow();
    }

    public OrganizationView get(UserId caller, OrgId org) {
        return organizations.view(org, caller).orElseThrow(() -> {
            access.check(caller, org, Permission.ORG_READ);
            return new IllegalStateException();
        });
    }

    @Transactional
    public OrganizationView update(UserId caller, OrgId org, OrganizationChanges changes) {
        var locked = organizations.lock(org);
        access.check(caller, org, Permission.ORG_UPDATE); // the caller may have been demoted
        var current = locked.orElseThrow(IllegalStateException::new);
        boolean slugChange = changes.slug() != null && !changes.slug().equals(current.slug());
        if (slugChange) access.check(caller, org, Permission.ORG_UPDATE_SLUG); // 403 FORBIDDEN for an Admin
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
