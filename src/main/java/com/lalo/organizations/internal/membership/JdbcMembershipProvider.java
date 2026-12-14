package com.lalo.organizations.internal.membership;

import com.lalo.identity.spi.MembershipProvider;
import com.lalo.identity.spi.MembershipStatus;
import com.lalo.identity.spi.OrganizationRole;
import com.lalo.organizations.internal.store.MembershipRepository;
import com.lalo.shared.OrgId;
import com.lalo.shared.UserId;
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
