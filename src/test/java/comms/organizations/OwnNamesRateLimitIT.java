package comms.organizations;

import static comms.identity.spi.MembershipStatus.*;
import static comms.identity.spi.OrganizationRole.*;
import static fixture.organizations.OrgRequests.*;
import static org.assertj.core.api.Assertions.*;

import comms.identity.*;
import comms.identity.spi.*;
import comms.shared.*;
import fixture.db.*;
import fixture.identity.*;
import fixture.organizations.*;
import java.util.*;
import org.junit.jupiter.api.Test;

@AccessWebTest
@org.springframework.context.annotation.Import(InvitationRows.class)
@org.springframework.test.context.TestPropertySource(
        properties = {
            "comms.rate-limits.policies.member-names.limits[0].capacity=2",
            "comms.rate-limits.policies.member-names.limits[0].period=1h"
        })
@org.junit.jupiter.api.DisplayName("ORG-17 ORG-18 own names")
class OwnNamesRateLimitIT extends JoinNameFixture {
    @Test
    void charges() {
        String path = r.workspacePath + "/members/me";
        rows.put(r.org, r.user, OWNER, LEFT);
        error(r.patch(path, Map.of()), 403, "NOT_A_MEMBER");
        rows.put(r.org, r.user, OWNER, ACTIVE);
        expect(r.patch(path, Map.of()), 200);
        expect(r.patch(path, Map.of("nickname", "x")), 400);
        var denied = r.patch(path, Map.of());
        error(denied, 429, "RATE_LIMITED");
        assertThat(denied.getHeaders().getFirst("Retry-After")).isNotBlank();
    }
}
