package com.lalo.organizations;

import static com.lalo.identity.spi.MembershipStatus.*;
import static com.lalo.identity.spi.OrganizationRole.*;
import static fixture.organizations.OrgRequests.*;
import static org.assertj.core.api.Assertions.*;

import com.lalo.identity.spi.*;
import com.lalo.shared.*;
import fixture.identity.*;
import fixture.organizations.*;
import java.util.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;

@AccessWebTest
class RoleChangeIT {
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
    void changes() {
        rows.put(r.org, r.user, OWNER, ACTIVE);
        error(r.send("DELETE", r.path + "/members/1-2-3-4-5", null, null), 400, "VALIDATION_FAILED");
        var target = new OrgRequests(port);
        error(r.role(r.path, target.user, "ADMIN"), 404, "MEMBER_NOT_FOUND");
        for (var status : List.of(LEFT, REMOVED)) {
            rows.put(r.org, target.user, MEMBER, status);
            error(r.role(r.path, target.user, "OWNER"), 404, "MEMBER_NOT_FOUND");
        }
        rows.put(r.org, target.user, MEMBER, ACTIVE);
        expect(r.role(r.path, target.user, "MEMBER"), 200);
        assertThat(expect(r.get(r.path + "/audit-log"), 200).get("items")).isEmpty();
        for (String role : List.of("ADMIN", "MEMBER", "OWNER", "ADMIN")) {
            var result = expect(r.role(r.path, target.user, role), 200);
            assertThat(result.at("/details/role").asString()).isEqualTo(role);
        }
        var entries = expect(r.get(r.path + "/audit-log"), 200).get("items");
        assertThat(entries).hasSize(4);
        assertThat(entries.at("/0/action").asString()).isEqualTo("MEMBER_ROLE_CHANGED");
        assertThat(entries.at("/0/details/from").asString()).isEqualTo("OWNER");
        assertThat(entries.at("/0/details/to").asString()).isEqualTo("ADMIN");
        error(target.role(r.path, r.user, "MEMBER"), 403, "FORBIDDEN");
        error(r.role(r.path, r.user, "MEMBER"), 409, "LAST_OWNER");
        assertThat(expect(r.patch(r.path + "/members/bad", Map.of("role", "MEMBER")), 400)
                        .at("/errors/0/field")
                        .asString())
                .isEqualTo("userId");
        error(r.patch(r.path + "/members/" + target.user.value(), Map.of()), 400, "VALIDATION_FAILED");
        expect(r.role(r.path, target.user, "OWNER"), 200);
        expect(r.role(r.path, r.user, "MEMBER"), 200);
    }
}
