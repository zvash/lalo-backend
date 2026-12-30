package comms.organizations.internal.membership;

import comms.identity.spi.MembershipProvider;
import comms.identity.spi.MembershipStatus;
import comms.identity.spi.OrganizationRole;
import comms.organizations.internal.store.MembershipRepository;
import comms.shared.OrgId;
import comms.shared.UserId;
import java.util.Optional;
import org.springframework.context.annotation.Lazy;
import org.springframework.stereotype.Component;

@Component
class JdbcMembershipProvider implements MembershipProvider {
    private final MembershipRepository memberships;

    JdbcMembershipProvider(@Lazy MembershipRepository memberships) {
        this.memberships = memberships;
    }

    @Override
    public Optional<Membership> find(OrgId orgId, UserId userId) {
        return memberships
                .find(orgId, userId)
                .map(row -> new Membership(
                        OrganizationRole.valueOf(row.role().name()),
                        MembershipStatus.valueOf(row.status().name())));
    }
}
