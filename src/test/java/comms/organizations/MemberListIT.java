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
class MemberListIT {
    @Autowired
    MembershipRows rows;

    @LocalServerPort
    int port;

    OrgRequests r;

    @BeforeEach
    void setup() {
        r = new OrgRequests(port);
    }

    String path;

    void seed(OrganizationRole role) {
        path = r.workspacePath + "/members";
        rows.put(r.org, r.user, role, ACTIVE);
        for (var status : List.of(ACTIVE, ACTIVE, LEFT, REMOVED))
            rows.put(r.org, new UserId(UUID.randomUUID()), MEMBER, status);
    }

    @Test
    void visibility() {
        seed(OWNER);
        assertThat(expect(r.get(path + "?status=INVALID"), 400)
                        .at("/errors/0/field")
                        .asString())
                .isEqualTo("status");
        for (var role : List.of(OWNER, ADMIN)) {
            rows.put(r.org, r.user, role, ACTIVE);
            var items = expect(r.get(path), 200).get("items");
            assertThat(items).hasSize(5);
            for (var item : items) {
                var d = item.get("details");
                assertThat(d.propertyNames())
                        .containsExactlyInAnyOrder("role", "status", "joinedAt", "endedAt", "email");
                assertThat(d.get("email").asString()).contains("@");
                assertThat(d.get("endedAt").isNull())
                        .isEqualTo(d.get("status").asString().equals("ACTIVE"));
            }
            for (var status : MembershipStatus.values()) {
                var filtered = expect(r.get(path + "?status=" + status), 200).get("items");
                assertThat(filtered).hasSize(status == ACTIVE ? 3 : 1);
                for (var item : filtered)
                    assertThat(item.at("/details/status").asString()).isEqualTo(status.name());
            }
        }
        rows.put(r.org, r.user, MEMBER, ACTIVE);
        for (var suffix : List.of("", "?status=ACTIVE")) {
            var items = expect(r.get(path + suffix), 200).get("items");
            assertThat(items).hasSize(3);
            for (var item : items)
                assertThat(item.propertyNames()).containsExactlyInAnyOrder("userId", "username", "nickname");
        }
        for (var status : List.of(LEFT, REMOVED)) {
            error(r.get(path + "?status=" + status), 403, "FORBIDDEN");
        }
        error(new OrgRequests(port).get(path), 404, "ORGANIZATION_NOT_FOUND");
        for (var status : List.of(LEFT, REMOVED)) {
            rows.put(r.org, r.user, MEMBER, status);
            error(r.get(path), 403, "NOT_A_MEMBER");
        }
    }

    @Test
    void scopedPages() {
        seed(ADMIN);
        var other = new OrgId(UUID.randomUUID());
        rows.put(other, r.user, MEMBER, ACTIVE);
        String cursor = "";
        var seen = new ArrayList<String>();
        for (int size : new int[] {2, 2, 1}) {
            var page = expect(r.get(path + "?limit=2" + cursor), 200);
            assertThat(page.get("items")).hasSize(size);
            for (var item : page.get("items")) seen.add(item.get("userId").asString());
            if (size == 1) assertThat(page.get("nextCursor").isNull()).isTrue();
            else {
                cursor = "&cursor=" + page.get("nextCursor").asString();
                var cross = expect(
                        r.get("/v1/workspaces/"
                                + MembershipRows.workspace(other).value() + "/members?limit=2" + cursor),
                        200);
                for (var item : cross.get("items")) {
                    assertThat(item.get("userId").asString())
                            .isEqualTo(r.user.value().toString());
                    assertThat(item.has("details")).isFalse();
                }
            }
        }
        assertThat(seen).isSorted().doesNotHaveDuplicates();
        assertThat(expect(r.get(path + "?cursor=bad"), 400)
                        .at("/errors/0/field")
                        .asString())
                .isEqualTo("cursor");
    }
}
