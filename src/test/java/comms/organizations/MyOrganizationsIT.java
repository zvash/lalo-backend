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
class MyOrganizationsIT {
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
    void orderAndVisibility() {
        var a = new OrgId(new UUID(1, System.nanoTime()));
        var b = new OrgId(new UUID(2, System.nanoTime()));
        rows.put(b, r.user, ADMIN, ACTIVE);
        rows.put(a, r.user, MEMBER, ACTIVE);
        rows.put(r.org, r.user, MEMBER, LEFT);
        var hidden = new OrgId(UUID.randomUUID());
        rows.put(hidden, r.user, OWNER, ACTIVE);
        rows.organizationStatus(hidden, "DELETING");
        rows.jdbc()
                .sql("update org.organization_member set joined_at=now() where user_id=?")
                .param(r.user.value())
                .update();
        var workspaces = expect(r.get("/v1/me/workspaces"), 200);
        assertThat(workspaces.isArray()).isTrue();
        assertThat(workspaces.size()).isEqualTo(2);
        for (var workspace : workspaces) {
            assertThat(workspace.propertyNames())
                    .containsExactlyInAnyOrder(
                            "workspaceId",
                            "orgId",
                            "organizationName",
                            "name",
                            "slug",
                            "role",
                            "organizationRole",
                            "username",
                            "fullName",
                            "displayName");
            assertThat(workspace.get("username").asString()).startsWith("fx-");
            assertThat(workspace.get("displayName").isNull()).isTrue();
        }
        var page = expect(r.get("/v1/orgs?limit=1"), 200);
        assertThat(page.at("/items/0/id").asString()).isEqualTo(a.value().toString());
        var last =
                expect(r.get("/v1/orgs?limit=1&cursor=" + page.get("nextCursor").asString()), 200);
        assertThat(last.at("/items/0/id").asString()).isEqualTo(b.value().toString());
        assertThat(last.get("nextCursor").isNull()).isTrue();
        error(r.get("/v1/orgs?cursor=bad"), 400, "VALIDATION_FAILED");
        for (var response : List.of(r.get("/v1/me"), r.patch("/v1/me", Map.of("fullName", "Changed")))) {
            var array = expect(response, 200).get("memberships");
            assertThat(array).hasSize(2);
            for (var item : array) {
                assertThat(item.get("username").asString()).startsWith("fx-");
                assertThat(item.get("nickname").isNull()).isTrue();
            }
            assertThat(page.at("/items/0").has("username")).isFalse();
            assertThat(array.at("/0/orgId").asString()).isEqualTo(a.value().toString());
            assertThat(array.at("/1/orgId").asString()).isEqualTo(b.value().toString());
        }
    }
}
