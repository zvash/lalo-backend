package comms;

import static fixture.isolation.Actor.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import comms.identity.spi.*;
import comms.shared.*;
import fixture.db.OwnerJdbc;
import fixture.isolation.*;
import fixture.organizations.MembershipRows;
import fixture.realtime.*;
import fixture.security.TestIssuer;
import java.time.Duration;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.GenericContainer;

class TwoInstanceRealtimeIT {
    private static void subscribers(GenericContainer<?> valkey, String user, int count) {
        await().untilAsserted(() -> assertThat(
                        valkey.execInContainer("valkey-cli", "--raw", "PUBSUB", "NUMSUB", "rt:u:{" + user + "}")
                                .getStdout()
                                .trim())
                .endsWith("\n" + count));
    }

    @Test
    void cluster() throws Exception {
        try (var db = PostgresTestConfiguration.container();
                var valkey = new GenericContainer<>(TestImages.VALKEY).withExposedPorts(6379);
                var issuer = new TestIssuer()) {
            db.start();
            valkey.start();
            try (var a = RealtimeInstance.start("a", db, valkey, issuer);
                    var b = RealtimeInstance.start("b", db, valkey, issuer)) {
                TokenSource tokens = actor ->
                        issuer.token(c -> c.subject(actor.name()).claim("email", actor.name() + "@example.test"));
                var http = new IsolationClient(a.port(), tokens);
                var owner = tokens.token(OLIVIA);
                var peer = tokens.token(INES);
                var uid = http.get(OLIVIA, "/v1/me").get("userId").asString();
                var pid = http.get(INES, "/v1/me").get("userId").asString();
                var org = RealtimeClient.createWorkspace(a.port(), owner);
                var rows = new MembershipRows(new OwnerJdbc(db).client());
                rows.put(
                        new comms.shared.OrgId(UUID.fromString(http.get(OLIVIA, "/v1/me/workspaces")
                                .at("/0/orgId")
                                .asString())),
                        new UserId(UUID.fromString(pid)),
                        OrganizationRole.MEMBER,
                        MembershipStatus.ACTIVE);
                var base = "/v1/workspaces/" + org;
                var path = base + "/conversations/";
                var dm = http.send(OLIVIA, "POST", path + "direct", Map.of("userId", pid))
                        .expect(201)
                        .get("id")
                        .asString();
                await().until(() -> rows.jdbc()
                                .sql("select count(*) from modulith.event_publication")
                                .query(Long.class)
                                .single()
                        == 0);
                var ticket = RealtimeClient.ticket(a.port(), owner);
                try (var first = a.open(owner);
                        var second = new RealtimeClient(b.port(), ticket);
                        var remote = b.open(peer);
                        var local = a.open(peer)) {
                    second.ready();
                    assertThat(RawWebSocket.upgrade(a.port(), "?ticket=" + ticket, ""))
                            .isEqualTo(401);
                    subscribers(valkey, uid, 2);
                    var message = http.send(
                                    OLIVIA,
                                    "POST",
                                    path + dm + "/messages",
                                    Map.of("text", "hello", "clientMessageId", UUID.randomUUID()))
                            .expect(201);
                    for (var socket : List.of(first, second, remote, local))
                        assertThat(socket.next("message.created").at("/data/message/id"))
                                .isEqualTo(message.get("id"));
                    var group = http.send(
                                    OLIVIA, "POST", path + "groups", Map.of("name", "Test", "memberIds", List.of(pid)))
                            .expect(201)
                            .get("id")
                            .asString();
                    for (var socket : List.of(first, second, remote, local)) {
                        assertThat(socket.next("conversation.created")
                                        .at("/data/conversationId")
                                        .asString())
                                .isEqualTo(group);
                        socket.next("message.created");
                    }
                    http.send(OLIVIA, "DELETE", path + group + "/members/" + pid, null)
                            .expect(204);
                    for (var socket : List.of(remote, local)) socket.next("conversation.left");
                    for (var socket : List.of(first, second)) {
                        socket.next("message.created");
                        socket.next("conversation.updated");
                    }
                    var extras = new ArrayList<RealtimeClient>();
                    try {
                        for (int i = 0; i < 4; i++) {
                            extras.add(a.open(owner));
                            extras.add(b.open(owner));
                        }
                        try (var extra = new RealtimeClient(b.port(), RealtimeClient.ticket(a.port(), owner))) {
                            assertThat(extra.closeCode()).isEqualTo(4003);
                        }
                    } finally {
                        extras.forEach(RealtimeClient::close);
                    }
                    long start = System.nanoTime();
                    http.send(OLIVIA, "DELETE", base + "/members/" + pid, null).expect(204);
                    for (var socket : List.of(remote, local))
                        assertThat(socket.next("membership.removed")
                                        .get("workspaceId")
                                        .asString())
                                .isEqualTo(org);
                    assertThat(Duration.ofNanos(System.nanoTime() - start)).isLessThan(Duration.ofSeconds(10));
                    b.close();
                    second.next("server.shutdown");
                    assertThat(second.closeCode()).isEqualTo(1012);
                    subscribers(valkey, uid, 1);
                    try (var reconnect = a.open(owner)) {
                        http.send(
                                        OLIVIA,
                                        "PATCH",
                                        path + dm + "/messages/"
                                                + message.get("id").asString(),
                                        Map.of("text", "edited"))
                                .expect(200);
                        first.next("message.updated");
                        reconnect.next("message.updated");
                        local.quiet();
                    }
                }
                subscribers(valkey, uid, 0);
            }
        }
    }
}
