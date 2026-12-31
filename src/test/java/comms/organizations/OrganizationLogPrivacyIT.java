package comms.organizations;

import static fixture.organizations.OrgRequests.*;
import static org.assertj.core.api.Assertions.assertThat;

import fixture.FreshLogging;
import fixture.identity.AccessWebTest;
import fixture.organizations.*;
import java.util.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.boot.test.system.*;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.*;

@ExtendWith(OutputCaptureExtension.class)
class OrganizationLogPrivacyIT {
    @Nested
    @AccessWebTest
    @ExtendWith(FreshLogging.class)
    @DirtiesContext
    @TestPropertySource(properties = "logging.level.root=INFO")
    @org.springframework.context.annotation.Import(fixture.organizations.InvitationRows.class)
    class Production extends JoinNameFixture {
        @Test
        void info(CapturedOutput output) {
            check(this, output);
        }
    }

    @Nested
    @AccessWebTest
    @ExtendWith(FreshLogging.class)
    @DirtiesContext
    @ActiveProfiles("local")
    @TestPropertySource(properties = {"spring.docker.compose.enabled=false", "management.server.port=0"})
    @org.springframework.context.annotation.Import(fixture.organizations.InvitationRows.class)
    class Local extends JoinNameFixture {
        @Test
        void debug(CapturedOutput output) {
            check(this, output);
        }
    }

    void check(JoinNameFixture f, CapturedOutput output) {
        String name = "u-" + UUID.randomUUID().toString().substring(0, 18);
        String nick = "NickCanary" + UUID.randomUUID();
        var r = f.r;
        var created = expect(
                r.send("POST", "/v1/orgs", Map.of("name", "Test", "slug", slug(), "username", name), UUID.randomUUID()),
                201);
        var id = new comms.shared.OrgId(UUID.fromString(created.get("id").asString()));
        var base = "/v1/workspaces/" + r.firstWorkspace(id).value();
        var b = new OrgRequests(f.port);
        String accept = f.offers.path(id, f.offers.create(id, r.user, b.token.substring(5) + "@probe.test", "MEMBER"))
                + "/accept";
        expect(b.send("POST", accept, Map.of("username", name + ".."), null), 400);
        expect(b.send("POST", accept, Map.of("username", name), null), 409);
        expect(b.send("POST", accept, Map.of("username", name + "b"), null), 200);
        String path = base + "/members/me";
        expect(r.patch(path, Map.of("nickname", nick)), 200);
        expect(r.patch(path, Map.of("nickname", nick.repeat(3))), 400);
        expect(r.patch(path, Map.of("username", name + "b")), 409);
        for (int i = 3; i < 20; i++) expect(r.patch(path, Map.of("nickname", nick)), 200);
        expect(r.patch(path, Map.of("nickname", nick)), 429);
        expect(r.get(base + "/members"), 200);
        var list = base + "/conversations/";
        var dm = expect(r.send("POST", list + "direct", Map.of("userId", b.user.value()), null), 201);
        expect(r.get(list + dm.get("id").asString()), 200);
        var group = expect(
                r.send(
                        "POST",
                        list + "groups",
                        Map.of("name", "Test", "memberIds", List.of(b.user.value())),
                        UUID.randomUUID()),
                201);
        for (String suffix : List.of("/messages", "/members"))
            expect(r.get(list + group.get("id").asString() + suffix), 200);
        assertThat(output.getAll().contains(name) || output.getAll().contains(nick))
                .isFalse();
    }
}
