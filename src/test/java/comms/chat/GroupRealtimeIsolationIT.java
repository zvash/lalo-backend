package comms.chat;

import static comms.identity.spi.MembershipStatus.ACTIVE;
import static comms.identity.spi.OrganizationRole.*;
import static org.assertj.core.api.Assertions.*;
import static org.awaitility.Awaitility.await;

import comms.organizations.events.MemberRole;
import comms.shared.WorkspaceId;
import fixture.chat.ChatRequests;
import fixture.realtime.RealtimeClient;
import java.util.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;

@Tag("isolation")
@org.springframework.context.annotation.Import(ExitCleanupHold.class)
@org.springframework.test.context.bean.override.mockito.MockitoSpyBean(
        types = comms.chat.internal.group.WorkspaceExits.class)
class GroupRealtimeIsolationIT extends GroupFixture {
    @Autowired
    ExitCleanupHold hold;

    final List<RealtimeClient> sockets = new ArrayList<>();

    RealtimeClient connect(ChatRequests user) {
        var socket = new RealtimeClient(port, RealtimeClient.ticket(port, user.token));
        sockets.add(socket);
        socket.ready();
        return socket;
    }

    @AfterEach
    void close() {
        try {
            hold.resume();
        } finally {
            sockets.forEach(RealtimeClient::close);
        }
    }

    void change(RealtimeClient participant, String type) throws Exception {
        assertThat(participant
                        .next("message.created")
                        .at("/data/message/system/type")
                        .asString())
                .isEqualTo(type);
        participant.next("conversation.updated");
    }

    void safe(RealtimeClient socket, String type, String reason) throws Exception {
        var frame = socket.next(type);
        if (reason != null) assertThat(frame.at("/data/reason").asString()).isEqualTo(reason);
        assertThat(frame.toString().contains("Confidential")
                        || frame.toString().contains("Private message")
                        || frame.toString().contains("\"Group\""))
                .isFalse();
    }

    @Test
    void formerMembers() throws Exception {
        var other = new WorkspaceId(UUID.randomUUID());
        var gus = new ChatRequests(port);
        rows.put(other, gus.user, MEMBER, ACTIVE);
        var dual = member();
        rows.put(org, dual.user, OWNER, ACTIVE);
        rows.put(other, dual.user, OWNER, ACTIVE);
        connect(dual);
        connect(gus);
        connect(admin);
        connect(member());
        var left = member();
        var removed = member();
        var exited = member();
        var revoked = member();
        var returning = member();
        var p = connect(b);
        var id = createGroup(a, b, left, removed, exited, revoked, returning);
        p.next("conversation.created");
        p.next("message.created");
        var l = connect(left);
        done(leave(left, id));
        safe(l, "conversation.left", "left");
        change(p, "memberLeft");
        var r = connect(removed);
        done(remove(a, id, removed.user.value()));
        safe(r, "conversation.left", "removed");
        change(p, "memberRemoved");
        // This registry is shared by test contexts. Finish prior deliveries before
        // deliberately holding exactly the three workspace exits below.
        hold.resume();
        hold.fail();
        var e = connect(exited);
        var v = connect(revoked);
        var back = connect(returning);
        memberships.leave(exited.user, org);
        safe(e, "membership.removed", null);
        memberships.remove(admin.user, org, revoked.user);
        safe(v, "membership.removed", null);
        memberships.leave(returning.user, org);
        safe(back, "membership.removed", null);
        tx.executeWithoutResult(s -> memberships.join(
                fixture.organizations.MembershipRows.organization(org), returning.user, MemberRole.MEMBER));
        await().untilAsserted(() -> {
            assertThat(hold.publications().findIncompletePublications()).hasSize(3);
            assertThat(rows.jdbc()
                            .sql(
                                    "select count(*) from modulith.event_publication where status='FAILED' and listener_id='chat.workspace-exit'")
                            .query(Long.class)
                            .single())
                    .isEqualTo(3);
        });
        body(rename(a, id, "Confidential"), 200);
        change(p, "groupRenamed");
        addPeople(a, id, member());
        change(p, "membersAdded");
        var mid = post(id);
        p.next("message.created");
        body(a.edit(org, id, mid, Map.of("text", "Private message edited")), 200);
        p.next("message.updated");
        body(a.deleteMessage(org, id, mid), 200);
        p.next("message.deleted");
        hold.resume();
        safe(back, "conversation.left", "leftWorkspace");
        for (int i = 0; i < 3; i++) change(p, "memberLeftWorkspace");
        body(send(id, UUID.randomUUID()), 201);
        p.next("message.created");
        try (var pool = java.util.concurrent.Executors.newVirtualThreadPerTaskExecutor()) {
            for (var task : sockets.stream()
                    .map(s -> pool.submit(() -> {
                        s.quiet();
                        return true;
                    }))
                    .toList()) task.get();
        }
    }
}
