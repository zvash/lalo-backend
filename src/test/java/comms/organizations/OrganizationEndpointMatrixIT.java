package comms.organizations;

import static comms.identity.spi.MembershipStatus.*;
import static comms.identity.spi.OrganizationRole.*;
import static fixture.organizations.OrgRequests.*;
import static org.assertj.core.api.Assertions.*;

import comms.identity.spi.*;
import comms.shared.*;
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
@org.springframework.context.annotation.Import(InvitationRows.class)
class OrganizationEndpointMatrixIT {
    @Autowired
    MembershipRows rows;

    @Autowired
    InvitationRows invitations;

    @LocalServerPort
    int port;

    OrgRequests r;

    @BeforeEach
    void setup() {
        r = new OrgRequests(port);
    }

    enum Operation {
        READ(200, 200, 200),
        OWN_NAMES(200, 200, 200),
        NAME(200, 200, 403),
        SLUG(200, 403, 403),
        MEMBERS(200, 200, 200),
        PROMOTE(200, 403, 403),
        REMOVE_MEMBER(204, 204, 403),
        REMOVE_ADMIN(204, 403, 403),
        LEAVE(204, 204, 204),
        INVITE_MEMBER(200, 200, 403),
        INVITE_ADMIN(200, 403, 403),
        LIST_INVITATIONS(200, 200, 403),
        RESEND_MEMBER(200, 200, 403),
        RESEND_ADMIN(200, 403, 403),
        REVOKE(204, 204, 403);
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

        var collection = r.path + "/invitations";
        var id = UUID.randomUUID();
        if (caller != Caller.UNKNOWN
                && (op == Operation.RESEND_ADMIN || op == Operation.RESEND_MEMBER || op == Operation.REVOKE)) {
            id = invitations.create(
                    r.org, target, "matrix@acme.test", op == Operation.RESEND_MEMBER ? "MEMBER" : "ADMIN");
            invitations.expire(id);
        }
        var response =
                switch (op) {
                    case OWN_NAMES -> r.patch(r.workspacePath + "/members/me", Map.of("nickname", "My name"));
                    case READ -> r.get(r.path);
                    case NAME -> r.patch(r.path, Map.of("name", "Design"));
                    case SLUG -> r.patch(r.path, Map.of("slug", slug()));
                    case MEMBERS -> r.get(r.workspacePath + "/members");
                    case PROMOTE -> r.role(r.workspacePath, target, "ADMIN");
                    case REMOVE_MEMBER, REMOVE_ADMIN -> r.remove(r.workspacePath, target);
                    case LEAVE -> r.leave(r.workspacePath);
                    case INVITE_MEMBER, INVITE_ADMIN ->
                        r.send(
                                "POST",
                                collection,
                                Map.of(
                                        "emails",
                                        List.of("matrix@acme.test"),
                                        "role",
                                        op == Operation.INVITE_MEMBER ? "MEMBER" : "ADMIN"),
                                UUID.randomUUID());
                    case LIST_INVITATIONS -> r.get(collection);
                    case RESEND_MEMBER, RESEND_ADMIN ->
                        r.send("POST", collection + "/" + id + "/resend", null, UUID.randomUUID());
                    case REVOKE -> r.send("DELETE", collection + "/" + id, null, null);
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
