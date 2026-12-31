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
class MemberRemovalIT {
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
    void permissions() {
        rows.put(r.org, r.user, OWNER, ACTIVE);
        var admin = new OrgRequests(port);
        rows.put(r.org, admin.user, ADMIN, ACTIVE);
        error(admin.remove(r.workspacePath, r.user), 403, "FORBIDDEN");
        for (var caller : List.of(r, admin))
            error(caller.remove(r.workspacePath, caller.user), 409, "CANNOT_REMOVE_SELF");
        assertThat(expect(r.get(r.path + "/audit-log"), 200).get("items")).isEmpty();
        for (var role : OrganizationRole.values()) {
            var user = new UserId(UUID.randomUUID());
            rows.put(r.org, user, role, ACTIVE);
            if (role != MEMBER) error(admin.remove(r.workspacePath, user), 403, "FORBIDDEN");
            expect(r.remove(r.workspacePath, user), 204);
            error(r.remove(r.workspacePath, user), 404, "MEMBER_NOT_FOUND");
        }
        error(r.remove(r.workspacePath, new UserId(UUID.randomUUID())), 404, "MEMBER_NOT_FOUND");
        assertThat(expect(r.get(r.path + "/audit-log"), 200).get("items")).hasSize(3);
    }

    @Test
    void immediateRevocation() {
        rows.put(r.org, r.user, ADMIN, ACTIVE);
        var target = new OrgRequests(port);
        rows.put(r.org, target.user, MEMBER, ACTIVE);
        expect(r.remove(r.workspacePath, target.user), 204);
        for (var response : List.of(
                target.get(r.path),
                target.get(r.workspacePath + "/members"),
                target.patch(r.path, Map.of("name", "Test")),
                target.leave(r.workspacePath))) error(response, 403, "NOT_A_MEMBER");
        assertThat(expect(target.get("/v1/orgs"), 200).get("items")).isEmpty();
        assertThat(expect(target.get("/v1/me"), 200).get("memberships")).isEmpty();
        assertThat(expect(r.get(r.path + "/audit-log"), 200)
                        .at("/items/0/action")
                        .asString())
                .isEqualTo("MEMBER_REMOVED");
    }
}
