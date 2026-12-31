package comms.realtime;

import static fixture.organizations.OrgRequests.expect;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import comms.identity.spi.*;
import fixture.chat.ChatRequests;
import fixture.identity.AccessWebTest;
import fixture.organizations.MembershipRows;
import fixture.realtime.RealtimeClient;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.MediaType;

@AccessWebTest
@org.junit.jupiter.api.TestMethodOrder(org.junit.jupiter.api.MethodOrderer.OrderAnnotation.class)
class RealtimeDeliveryIT {
    @LocalServerPort
    int port;

    private RealtimeClient open(ChatRequests caller) {
        var socket = new RealtimeClient(port, RealtimeClient.ticket(port, caller.token));
        socket.ready();
        return socket;
    }

    @Test
    @org.junit.jupiter.api.Order(1)
    void dmLifecycleAndPrivateRead(
            @Autowired MembershipRows rows, @Autowired MeterRegistry meters, @Autowired StringRedisTemplate redis)
            throws Exception {
        var a = new ChatRequests(port);
        var b = new ChatRequests(port);
        var c = new ChatRequests(port);
        var org = a.workspace;
        for (var member : List.of(a, b, c))
            rows.put(org, member.user, OrganizationRole.MEMBER, MembershipStatus.ACTIVE);
        try (var first = open(a);
                var second = open(a);
                var peer = open(b);
                var outsider = open(c)) {
            var participants = List.of(first, second, peer);
            var view = expect(a.direct(org, b.user), 201);
            var id = UUID.fromString(view.get("id").asString());
            for (var client : participants) {
                var created = client.next("conversation.created");
                assertThat(created.at("/data/conversationId")).isEqualTo(view.get("id"));
                assertThat(created.at("/data/createdAt")).isEqualTo(view.get("createdAt"));
                assertThat(created.get("workspaceId").asString())
                        .isEqualTo(org.value().toString());
            }
            expect(a.direct(org, b.user), 200);
            var fanout = meters.summary("comms.realtime.fanout.receivers", "type", "message.created");
            double previousTotal = fanout.totalAmount();
            var sent = expect(a.send(org, id, Map.of("clientMessageId", UUID.randomUUID(), "text", "hello 🚀")), 201);
            for (var client : participants) {
                var message = client.next("message.created").at("/data/message");
                assertThat(message.get("previousSeq").asLong())
                        .isEqualTo(message.get("seq").asLong() - 1);
                for (String key : List.of("id", "seq", "version", "text", "createdAt", "senderId"))
                    assertThat(message.get(key)).isEqualTo(sent.get(key));
            }
            var mid = sent.get("id").asString();
            var edit = expect(a.edit(org, id, mid, Map.of("text", "updated")), 200);
            for (var client : participants) {
                var update = client.next("message.updated").at("/data/message");
                assertThat(update.get("text").asString()).isEqualTo("updated");
                assertThat(update.get("version").asInt()).isEqualTo(2);
                assertThat(update.get("editedAt")).isEqualTo(edit.get("editedAt"));
            }
            var read = expect(b.read(org, id, Map.of("lastReadSeq", 99)), 200);
            assertThat(peer.next("conversation.read").at("/data/lastReadSeq")).isEqualTo(read.get("lastReadSeq"));
            var deleted = expect(a.deleteMessage(org, id, mid), 200);
            for (var client : participants) {
                var event = client.next("message.deleted");
                assertThat(event.toString()).doesNotContain("text", "updated");
                assertThat(event.at("/data/message/version").asInt()).isEqualTo(3);
                assertThat(event.at("/data/message/deletedAt")).isEqualTo(deleted.get("deletedAt"));
            }
            var dropped = meters.counter("comms.realtime.dropped", "reason", "malformed");
            double before = dropped.count();
            redis.convertAndSend("rt:u:{" + a.user.value() + "}", "invalid");
            await().until(() -> dropped.count() > before);
            assertThat(meters.timer("comms.realtime.delivery", "type", "message.created")
                            .count())
                    .isGreaterThanOrEqualTo(3);
            assertThat(fanout.totalAmount() - previousTotal).isEqualTo(2);
            var hidden = meters.counter("comms.realtime.dropped", "reason", "organization");
            double previous = hidden.count();
            var header = """
                    {"v":1,"kind":"event","type":"message.created","workspaceId":"%s","sourceTime":"2026-12-16T00:00:00Z"}
                    """.formatted(UUID.randomUUID());
            redis.convertAndSend("rt:u:{" + a.user.value() + "}", header + "{\"hidden\":true}");
            await().until(() -> hidden.count() > previous);
            first.quiet();
            second.quiet();
            outsider.quiet();
        }
    }

    @Test
    @org.junit.jupiter.api.Order(2)
    void groupUserMessages(@Autowired MembershipRows rows) throws Exception {
        var a = new ChatRequests(port);
        var b = new ChatRequests(port);
        var c = new ChatRequests(port);
        var org = a.workspace;
        for (var member : List.of(a, b, c))
            rows.put(org, member.user, OrganizationRole.MEMBER, MembershipStatus.ACTIVE);
        try (var one = open(a);
                var two = open(a);
                var peer = open(b);
                var departing = open(c)) {
            var response = a.client
                    .post()
                    .uri(ChatRequests.path(org) + "groups")
                    .headers(h -> h.setBearerAuth(a.token))
                    .header("Idempotency-Key", UUID.randomUUID().toString())
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of("name", "Test", "memberIds", List.of(b.user.value(), c.user.value())))
                    .retrieve()
                    .toEntity(String.class);
            var id = UUID.fromString(expect(response, 201).get("id").asString());
            var all = List.of(one, two, peer, departing);
            for (var client : all) {
                client.next("conversation.created");
                client.next("message.created");
            }
            var first = expect(a.send(org, id, Map.of("clientMessageId", UUID.randomUUID(), "text", "First")), 201);
            for (var client : all)
                assertThat(client.next("message.created").at("/data/message/id"))
                        .isEqualTo(first.get("id"));
            var removed = a.client
                    .delete()
                    .uri(ChatRequests.path(org) + id + "/members/" + c.user.value())
                    .headers(h -> h.setBearerAuth(a.token))
                    .retrieve()
                    .toBodilessEntity();
            assertThat(removed.getStatusCode().value()).isEqualTo(204);
            departing.next("conversation.left");
            for (var client : List.of(one, two, peer)) {
                client.next("message.created");
                client.next("conversation.updated");
            }
            var next = expect(a.send(org, id, Map.of("clientMessageId", UUID.randomUUID(), "text", "Next")), 201);
            for (var client : List.of(one, two, peer))
                assertThat(client.next("message.created").at("/data/message/id"))
                        .isEqualTo(next.get("id"));
            for (var client : all) client.quiet();
        }
    }
}
