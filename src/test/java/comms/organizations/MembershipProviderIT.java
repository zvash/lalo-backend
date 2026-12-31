package comms.organizations;

import static comms.identity.spi.MembershipStatus.*;
import static comms.identity.spi.OrganizationRole.*;
import static org.assertj.core.api.Assertions.*;

import comms.identity.spi.*;
import comms.shared.*;
import fixture.identity.*;
import fixture.organizations.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

@AccessWebTest
class MembershipProviderIT {
    @Autowired
    MembershipRows rows;

    final OrgId org = new OrgId(UUID.randomUUID());
    final UserId user = new UserId(UUID.randomUUID());

    @Autowired
    MembershipProvider provider;

    @Test
    void readsCurrentState() {
        assertThat(provider.findOrganization(org, user)).isEmpty();
        rows.put(org, new UserId(UUID.randomUUID()), OWNER, ACTIVE);
        assertThat(provider.findOrganization(org, user)).isEmpty();
        for (var status : MembershipStatus.values()) {
            rows.put(org, user, ADMIN, status);
            assertThat(provider.findOrganization(org, user)).contains(new MembershipProvider.Membership(ADMIN, status));
        }
        for (String hidden : List.of("SUSPENDED", "DELETING")) {
            rows.organizationStatus(org, hidden);
            assertThat(provider.findOrganization(org, user)).isEmpty();
        }
    }
}
