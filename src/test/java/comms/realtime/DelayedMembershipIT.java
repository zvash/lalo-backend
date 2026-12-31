package comms.realtime;

import static fixture.organizations.OrgRequests.expect;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

import comms.identity.spi.*;
import comms.realtime.internal.fanout.FanoutPublisher;
import fixture.chat.ChatRequests;
import fixture.identity.AccessWebTest;
import fixture.organizations.*;
import fixture.realtime.RealtimeClient;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;

/** ID-11 must hold even when both listener workers stall after commit. */
@AccessWebTest
class DelayedMembershipIT {
    @MockitoSpyBean
    FanoutPublisher fanout;

    @Test
    void sweepWinsBeforeEitherPublish(@LocalServerPort int port, @Autowired MembershipRows rows) throws Exception {
        var owner = new OrgRequests(port);
        var sender = new ChatRequests(port);
        var peer = new OrgRequests(port);
        rows.put(owner.workspace, owner.user, OrganizationRole.OWNER, MembershipStatus.ACTIVE);
        rows.put(owner.workspace, sender.user, OrganizationRole.MEMBER, MembershipStatus.ACTIVE);
        rows.put(owner.workspace, peer.user, OrganizationRole.MEMBER, MembershipStatus.ACTIVE);
        var message = new CountDownLatch(1);
        var removal = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        var published = new CountDownLatch(2);
        try (var first = new RealtimeClient(port, RealtimeClient.ticket(port, peer.token));
                var second = new RealtimeClient(port, RealtimeClient.ticket(port, peer.token))) {
            first.ready();
            second.ready();
            var dm = UUID.fromString(expect(sender.direct(owner.workspace, peer.user), 201)
                    .get("id")
                    .asString());
            first.next("conversation.created");
            second.next("conversation.created");
            doAnswer(call -> {
                        message.countDown();
                        if (!release.await(20, TimeUnit.SECONDS)) throw new IllegalStateException();
                        call.callRealMethod();
                        published.countDown();
                        return null;
                    })
                    .when(fanout)
                    .publish(any(), any(), any());
            doAnswer(call -> {
                        removal.countDown();
                        if (!release.await(20, TimeUnit.SECONDS)) throw new IllegalStateException();
                        call.callRealMethod();
                        published.countDown();
                        return null;
                    })
                    .when(fanout)
                    .control(any(), any());
            try {
                expect(
                        sender.send(owner.workspace, dm, Map.of("clientMessageId", UUID.randomUUID(), "text", "held")),
                        201);
                assertThat(message.await(3, TimeUnit.SECONDS)).isTrue();
                long start = System.nanoTime();
                expect(owner.remove(owner.workspacePath, peer.user), 204);
                assertThat(removal.await(3, TimeUnit.SECONDS)).isTrue();
                for (var socket : List.of(first, second))
                    assertThat(socket.next("membership.removed")
                                    .at("/data/reason")
                                    .isNull())
                            .isTrue();
                assertThat(Duration.ofNanos(System.nanoTime() - start)).isLessThan(Duration.ofSeconds(10));
                assertThat(release.await(10, TimeUnit.SECONDS)).isFalse();
            } finally {
                release.countDown();
            }
            assertThat(published.await(3, TimeUnit.SECONDS)).isTrue();
            first.quiet();
            second.quiet();
            assertThat(first.closed).isNotDone();
            assertThat(second.closed).isNotDone();
        }
    }
}
