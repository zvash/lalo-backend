package comms.organizations;

import static comms.identity.spi.MembershipStatus.*;
import static comms.identity.spi.OrganizationRole.*;
import static fixture.organizations.OrgRequests.*;
import static org.assertj.core.api.Assertions.*;

import comms.identity.spi.*;
import comms.shared.*;
import fixture.identity.*;
import fixture.organizations.*;
import java.util.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;

@AccessWebTest
class LeaveOrganizationIT {
    @Autowired
    MembershipRows rows;

    @LocalServerPort
    int port;

    OrgRequests r;

    @BeforeEach
    void setup() {
        r = new OrgRequests(port);
    }

    @Test
    void leave() {
        rows.put(r.org, r.user, OWNER, ACTIVE);
        var last = r.leave(r.workspacePath);
        error(last, 409, "LAST_OWNER");
        assertThat(last.getBody()).contains("Make another member an Owner first.");
        assertThat(expect(r.get(r.path), 200).get("role").asString()).isEqualTo("OWNER");
        for (var role : OrganizationRole.values()) {
            var other = new OrgRequests(port);
            rows.put(r.org, other.user, role, ACTIVE);
            expect(other.leave(r.workspacePath), 204);
            error(other.leave(r.workspacePath), 403, "NOT_A_MEMBER");
            assertThat(expect(r.get(r.path + "/audit-log"), 200)
                            .at("/items/0/action")
                            .asString())
                    .isEqualTo("MEMBER_LEFT");
        }
    }
}
