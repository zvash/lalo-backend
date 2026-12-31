package comms.realtime;

import static fixture.organizations.OrgRequests.expect;
import static org.assertj.core.api.Assertions.assertThat;

import comms.identity.spi.*;
import comms.realtime.internal.fanout.*;
import fixture.chat.ChatRequests;
import fixture.identity.*;
import fixture.organizations.*;
import fixture.realtime.RealtimeClient;
import java.time.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.data.redis.core.StringRedisTemplate;

@AccessWebTest
class MembershipRealtimeIT {
    @LocalServerPort
    int port;

    @Autowired
    MembershipRows rows;

    @Autowired
    FanoutPublisher fanout;

    @Autowired
    StringRedisTemplate redis;

    private RealtimeClient open(OrgRequests user) {
        var socket = new RealtimeClient(port, RealtimeClient.ticket(port, user.token));
        socket.ready();
        return socket;
    }

    @Test
    void removalAndOtherOrganization() throws Exception {
        var a = new OrgRequests(port);
        var b = new ChatRequests(port);
        var u = new OrgRequests(port);
        rows.put(a.workspace, a.user, OrganizationRole.OWNER, MembershipStatus.ACTIVE);
        rows.put(b.workspace, b.user, OrganizationRole.OWNER, MembershipStatus.ACTIVE);
        for (var org : List.of(a.workspace, b.workspace))
            rows.put(org, u.user, OrganizationRole.MEMBER, MembershipStatus.ACTIVE);
        try (var first = open(u);
                var other = open(u)) {
            long start = System.nanoTime();
            expect(a.remove(a.workspacePath, u.user), 204);
            for (var socket : List.of(first, other)) {
                var exit = socket.next("membership.removed");
                assertThat(exit.at("/data/reason").asString()).isEqualTo("removed");
                assertThat(exit.path("workspaceId").asString())
                        .isEqualTo(a.workspace.value().toString());
            }
            assertThat(Duration.ofNanos(System.nanoTime() - start)).isLessThan(Duration.ofSeconds(10));
            var stale = new MembershipFrame(a.workspace.value(), UUID.randomUUID(), Instant.now(), "removed");
            fanout.control(u.user, stale);
            fanout.control(u.user, new MembershipFrame(a.workspace.value(), UUID.randomUUID(), Instant.now(), null));
            var header = """
 {"v":1,"kind":"event","type":"message.created","workspaceId":"%s","sourceTime":"2026-12-16T00:00:00Z"}
 """.formatted(a.workspace.value());
            redis.convertAndSend("rt:u:{" + u.user.value() + "}", header + "{}");
            var id = UUID.fromString(
                    expect(b.direct(b.workspace, u.user), 201).get("id").asString());
            for (var socket : List.of(first, other)) socket.next("conversation.created");
            expect(b.send(b.workspace, id, Map.of("clientMessageId", UUID.randomUUID(), "text", "visible")), 201);
            for (var socket : List.of(first, other)) socket.next("message.created");
            rows.put(a.workspace, u.user, OrganizationRole.MEMBER, MembershipStatus.ACTIVE);
            fanout.control(u.user, stale);
            // Observe both devices in the same window. Two sequential waits put the leave
            // exactly on the four-second sweep, which can legitimately report a null reason.
            try (var pool = java.util.concurrent.Executors.newVirtualThreadPerTaskExecutor()) {
                var quiet = pool.submit(() -> {
                    first.quiet();
                    return true;
                });
                other.quiet();
                quiet.get();
            }
            expect(u.leave(a.workspacePath), 204);
            for (var socket : List.of(first, other))
                assertThat(socket.next("membership.removed").at("/data/reason").asString())
                        .isEqualTo("left");
        }
    }

    @Test
    void independentSweep() throws Exception {
        var u = new OrgRequests(port);
        rows.put(u.workspace, u.user, OrganizationRole.MEMBER, MembershipStatus.ACTIVE);
        try (var socket = open(u)) {
            rows.put(u.workspace, u.user, OrganizationRole.MEMBER, MembershipStatus.LEFT);
            assertThat(socket.next("membership.removed").at("/data/reason").isNull())
                    .isTrue();
            socket.quiet();
            assertThat(socket.closed).isNotDone();
        }
    }
}
