package com.lalo.organizations.internal.membership;

import com.lalo.identity.spi.*;
import com.lalo.organizations.events.*;
import com.lalo.organizations.internal.store.MembershipRepository;
import com.lalo.shared.*;
import java.time.*;
import java.util.*;
import org.springframework.stereotype.Component;

@Component
class JdbcMembershipProvider implements MembershipProvider {
    private final MembershipRepository memberships;

    JdbcMembershipProvider(@org.springframework.context.annotation.Lazy MembershipRepository memberships) {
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
