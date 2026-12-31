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
@org.junit.jupiter.api.DisplayName("Q12 CHT-03 GRP-02 ORG-18 mixed direction text")
class RightToLeftTextIT extends JoinNameFixture {
    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(
            strings = {
                "سلام \u200fدنیا\u200f",
                "\u2067مرحبا\u2069 hello \u2066abc\u2069",
                "\u202bשלום\u202c 42",
                "👩‍💻 آرش",
                "۱\u200e۲"
            })
    void roundTrip(String text) throws Exception {
        var other = new OrgRequests(port);
        var org = expect(
                r.send(
                        "POST",
                        "/v1/orgs",
                        Map.of("name", text, "slug", slug(), "description", text),
                        UUID.randomUUID()),
                201);
        var id = new OrgId(UUID.fromString(org.get("id").asString()));
        String base = "/v1/orgs/" + id.value();
        expect(r.patch(base, Map.of("name", text, "description", text)), 200);
        var detail = expect(r.get(base), 200);
        assertThat(detail.get("description").asString()).isEqualTo(text);
        assertThat(detail.get("name").asString()).isEqualTo(text);
        assertThat(expect(r.get("/v1/me"), 200)
                        .get("memberships")
                        .valueStream()
                        .anyMatch(x -> text.equals(x.get("name").asString())))
                .isTrue();
        assertThat(expect(r.get("/v1/orgs"), 200)
                        .get("items")
                        .valueStream()
                        .anyMatch(x -> text.equals(x.get("name").asString())))
                .isTrue();
        var offer = offers.create(id, r.user, other.token.substring(5) + "@probe.test", "MEMBER");
        var path = offers.path(id, offer);
        assertThat(expect(other.get(path), 200).get("organizationName").asString())
                .isEqualTo(text);
        expect(other.send("POST", path + "/accept", null, null), 200);
        assertThat(expect(
                                other.patch(
                                        "/v1/workspaces/" + r.firstWorkspace(id).value() + "/members/me",
                                        Map.of("nickname", text)),
                                200)
                        .get("nickname")
                        .asString())
                .isEqualTo(text);
        assertThat(expect(r.get("/v1/workspaces/" + r.firstWorkspace(id).value() + "/members"), 200)
                        .get("items")
                        .valueStream()
                        .anyMatch(x -> text.equals(x.path("nickname").asString(""))))
                .isTrue();
        String list = "/v1/workspaces/" + r.firstWorkspace(id).value() + "/conversations";
        try (var socket =
                new fixture.realtime.RealtimeClient(port, fixture.realtime.RealtimeClient.ticket(port, r.token))) {
            socket.ready();
            var dm = expect(r.send("POST", list + "/direct", Map.of("userId", other.user.value()), null), 201);
            assertThat(dm.at("/otherUser/nickname").asString()).isEqualTo(text);
            socket.next("conversation.created");
            var group = expect(
                    r.send(
                            "POST",
                            list + "/groups",
                            Map.of("name", text, "memberIds", List.of(other.user.value())),
                            UUID.randomUUID()),
                    201);
            String url = list + "/" + group.get("id").asString();
            assertThat(socket.next("conversation.created").at("/data/name").asString())
                    .isEqualTo(text);
            socket.next("message.created");
            for (String next : List.of("Temporary", text)) {
                expect(r.patch(url, Map.of("name", next)), 200);
                assertThat(socket.next("message.created")
                                .at("/data/message/system/name")
                                .asString())
                        .isEqualTo(next);
                assertThat(socket.next("conversation.updated").at("/data/name").asString())
                        .isEqualTo(next);
            }
            assertThat(expect(r.get(url), 200).get("name").asString()).isEqualTo(text);
            assertThat(expect(r.get(list), 200).at("/items/0/name").asString()).isEqualTo(text);
            for (var items : List.of(
                    expect(r.get(url + "/members"), 200).get("items"),
                    expect(r.get(url + "/messages"), 200).get("people")))
                assertThat(items.valueStream()
                                .anyMatch(x -> text.equals(x.path("nickname").asString(""))))
                        .isTrue();
            var msg = expect(
                    r.send("POST", url + "/messages", Map.of("text", text, "clientMessageId", UUID.randomUUID()), null),
                    201);
            assertThat(socket.next("message.created").at("/data/message/text").asString())
                    .isEqualTo(text);
            String message = url + "/messages/" + msg.get("id").asString();
            for (String next : List.of("Temporary", text)) {
                expect(r.patch(message, Map.of("text", next)), 200);
                assertThat(socket.next("message.updated")
                                .at("/data/message/text")
                                .asString())
                        .isEqualTo(next);
            }
            assertThat(expect(r.get(url + "/messages"), 200).at("/items/0/text").asString())
                    .isEqualTo(text);
            assertThat(expect(r.get(url), 200).at("/lastMessage/text").asString())
                    .isEqualTo(text);
        }
    }

    @Test
    void normalize() {
        assertThat(expect(r.patch(r.workspacePath + "/members/me", Map.of("nickname", "é".repeat(100))), 200)
                        .get("nickname")
                        .asString())
                .isEqualTo("é".repeat(100));
    }
}
