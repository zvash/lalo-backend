package com.lalo.organizations;

import static com.lalo.identity.spi.MembershipStatus.*;
import static com.lalo.identity.spi.OrganizationRole.*;
import static fixture.organizations.OrgRequests.*;
import static org.assertj.core.api.Assertions.*;

import com.lalo.identity.spi.*;
import com.lalo.shared.*;
import fixture.identity.*;
import fixture.identity.PermissionMatrix.Caller;
import fixture.organizations.*;
import java.util.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;

@AccessWebTest
class OrganizationEndpointMatrixIT {
    @Autowired
    MembershipRows rows;

    @LocalServerPort
    int port;

    OrgRequests r;

    @BeforeEach
    void setup() {
        r = new OrgRequests(port);
    }

    enum Operation {
        READ(200, 200, 200),
        NAME(200, 200, 403),
        SLUG(200, 403, 403),
        MEMBERS(200, 200, 200),
        PROMOTE(200, 403, 403),
        REMOVE_MEMBER(204, 204, 403),
        REMOVE_ADMIN(204, 403, 403),
        LEAVE(204, 204, 204);
        final int owner, admin, member;

        Operation(int owner, int admin, int member) {
            this.owner = owner;
            this.admin = admin;
            this.member = member;
        }
    }

    static java.util.stream.Stream<Arguments> matrix() {
        return Arrays.stream(Operation.values())
                .flatMap(op -> Arrays.stream(Caller.values()).map(c -> Arguments.of(op, c)));
    }

    @ParameterizedTest(name = "{1} calls {0}")
    @MethodSource("matrix")
    void permissions(Operation op, Caller caller) {
        var target = new UserId(UUID.randomUUID());
        caller.setup(rows, r.org, r.user);
        if (caller != Caller.UNKNOWN) {
            rows.put(r.org, new UserId(UUID.randomUUID()), OWNER, ACTIVE);
            rows.put(r.org, target, op == Operation.REMOVE_ADMIN ? ADMIN : MEMBER, ACTIVE);
        }
        var response =
                switch (op) {
                    case READ -> r.get(r.path);
                    case NAME -> r.patch(r.path, Map.of("name", "Design"));
                    case SLUG -> r.patch(r.path, Map.of("slug", slug()));
                    case MEMBERS -> r.get(r.path + "/members");
                    case PROMOTE -> r.role(r.path, target, "ADMIN");
                    case REMOVE_MEMBER, REMOVE_ADMIN -> r.remove(r.path, target);
                    case LEAVE -> r.leave(r.path);
                };
        switch (caller) {
            case LEFT, REMOVED -> error(response, 403, "NOT_A_MEMBER");
            case UNKNOWN, NEVER_JOINED -> error(response, 404, "ORGANIZATION_NOT_FOUND");
            default -> {
                int status =
                        switch (caller) {
                            case OWNER -> op.owner;
                            case ADMIN -> op.admin;
                            case MEMBER -> op.member;
                            default -> throw new AssertionError();
                        };
                if (status == 403) error(response, 403, "FORBIDDEN");
                else {
                    var result = expect(response, status);
                    if (op == Operation.MEMBERS) {
                        assertThat(result.get("items")).hasSize(3);
                        for (var item : result.get("items"))
                            assertThat(item.has("details")).isEqualTo(caller != Caller.MEMBER);
                    }
                }
            }
        }
    }
}
