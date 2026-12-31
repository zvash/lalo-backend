package comms.identity;

import static comms.identity.spi.MembershipStatus.*;
import static comms.identity.spi.OrganizationRole.*;
import static fixture.identity.AccessRequests.denied;
import static org.assertj.core.api.Assertions.assertThat;

import comms.shared.UserId;
import comms.shared.internal.web.RequestKeys;
import fixture.identity.*;
import fixture.organizations.MembershipRows;
import fixture.web.ProblemAssertions;
import java.util.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

@ExtendWith(OutputCaptureExtension.class)
@AccessWebTest
class OrganizationAccessIT {
    @Test
    void misconfiguredHandlerFailsClosed(
            @Autowired @Qualifier("requestMappingHandlerMapping") RequestMappingHandlerMapping mappings,
            CapturedOutput output)
            throws Exception {
        var template = "/v1/orgs/{orgId}/unguarded";
        var mapping = RequestMappingInfo.paths(template)
                .methods(RequestMethod.GET)
                .options(mappings.getBuilderConfiguration())
                .build();
        var controller = new fixture.security.WhoAmIController();
        mappings.registerMapping(
                mapping,
                controller,
                controller.getClass().getDeclaredMethod("who", CurrentUser.class, comms.shared.UserPrincipal.class));
        try {
            int offset = output.getAll().length();
            var response = r.get("/v1/orgs/" + r.org.value() + "/unguarded");
            assertThat(response.getStatusCode().value()).isEqualTo(500);
            assertThat(response.getBody()).contains("INTERNAL_ERROR").doesNotContain("Invalid handler mapping");
            assertThat(output.getAll().substring(offset).lines().filter(line -> line.contains("Request failed")))
                    .singleElement()
                    .asString()
                    .contains(template, "ERROR")
                    .doesNotContain(r.token, "Invalid handler mapping");
        } finally {
            mappings.unregisterMapping(mapping);
        }
    }

    @Autowired
    MembershipRows members;

    @Autowired
    AccessProbeThings things;

    @Autowired
    StringRedisTemplate redis;

    AccessRequests r;

    @BeforeEach
    void init(@LocalServerPort int port) {
        r = new AccessRequests(port);
    }

    @Test
    void hidden() {
        var path = r.base + "/things/" + UUID.randomUUID();
        var unknown = r.get(path);
        denied(unknown, path, "ORGANIZATION_NOT_FOUND");
        members.put(r.org, new UserId(UUID.randomUUID()), OWNER, ACTIVE);
        var never = r.get(path);
        denied(never, path, "ORGANIZATION_NOT_FOUND");
        assertThat(never.getHeaders().headerNames())
                .isEqualTo(unknown.getHeaders().headerNames());
    }

    @Test
    void formerAndForeign() {
        var before = things.reads.get();
        var local = things.create(r.org.value());
        for (var status : List.of(LEFT, REMOVED)) {
            members.put(r.org, r.user, OWNER, status);
            for (var id : List.of(local, UUID.randomUUID())) {
                var path = r.base + "/things/" + id;
                denied(r.get(path), path, "NOT_A_MEMBER");
            }
        }
        assertThat(things.reads.get()).isEqualTo(before);
        members.put(r.org, r.user, MEMBER, ACTIVE);
        for (var id : List.of(things.create(UUID.randomUUID()), UUID.randomUUID())) {
            var path = r.base + "/things/" + id;
            denied(r.get(path), path, "THING_NOT_FOUND");
        }
        assertThat(r.get(r.base + "/things/" + local).getStatusCode().value()).isEqualTo(200);
    }

    @ParameterizedTest
    @EnumSource(
            value = PermissionMatrix.Caller.class,
            names = {"LEFT", "NEVER_JOINED", "MEMBER"})
    void denialCostsNothing(PermissionMatrix.Caller caller) {
        caller.setup(members, r.org, r.user);
        boolean restricted = caller == PermissionMatrix.Caller.MEMBER;
        var path = r.base + (restricted ? "/restricted-things" : "/things");
        var key = UUID.randomUUID();
        var stored = "comms:idem:"
                + RequestKeys.digest(new byte[0], "https://issuer.example", r.token.substring(5), key.toString());
        for (int i = 0; i < 5; i++) {
            denied(
                    r.post(path, key),
                    path,
                    caller.expected(restricted ? OrgPermission.AUDIT_READ : OrgPermission.ORG_READ));
            assertThat(redis.hasKey(stored)).isFalse();
        }
        members.put(r.org, r.user, ADMIN, ACTIVE);
        for (var id : List.of(key, UUID.randomUUID(), UUID.randomUUID())) {
            var result = r.post(path, id);
            assertThat(result.getStatusCode().value()).as(result.getBody()).isEqualTo(201);
            assertThat(result.getHeaders().containsHeader("Idempotent-Replayed"))
                    .isFalse();
        }
        assertThat(redis.hasKey(stored)).isTrue();
        assertThat(r.post(path, UUID.randomUUID()).getStatusCode().value()).isEqualTo(429);
    }

    @Test
    void removalBlocksReplay() {
        members.put(r.org, r.user, ADMIN, ACTIVE);
        var path = r.base + "/things";
        var key = UUID.randomUUID();
        assertThat(r.post(path, key).getStatusCode().value()).isEqualTo(201);
        int creates = things.creates.get(), replays = things.replays.get();
        members.put(r.org, r.user, ADMIN, REMOVED);
        var result = r.post(path, key);
        denied(result, path, "NOT_A_MEMBER");
        assertThat(result.getHeaders().containsHeader("Idempotent-Replayed")).isFalse();
        assertThat(things.creates.get()).isEqualTo(creates);
        assertThat(things.replays.get()).isEqualTo(replays);
        members.put(r.org, r.user, ADMIN, ACTIVE);
        assertThat(r.post(path, key).getHeaders().getFirst("Idempotent-Replayed"))
                .isEqualTo("true");
        var read = r.base + "/permissions/AUDIT_READ";
        assertThat(r.get(read).getStatusCode().value()).isEqualTo(204);
        members.put(r.org, r.user, MEMBER, ACTIVE);
        denied(r.get(read), read, "FORBIDDEN");
    }

    @Test
    void malformed() {
        ProblemAssertions.assertProblem(r.get("/v1/orgs/1-2-3-4-5/probe/things/" + UUID.randomUUID()), 400, """
{"type":"https://docs.app.example/errors/validation-failed","status":400,"title":"Some of the data is not valid.","detail":"Check the fields in the list.","code":"VALIDATION_FAILED","errors":[{"field":"orgId","reason":"INVALID_FORMAT","message":"Use the correct format."}]}
""");
    }
}
