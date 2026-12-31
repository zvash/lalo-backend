package comms.realtime.internal.listener;

import static org.assertj.core.api.Assertions.assertThat;

import comms.chat.events.*;
import comms.realtime.internal.envelope.Envelopes;
import comms.realtime.internal.fanout.FanoutPublisher;
import comms.shared.*;
import fixture.chat.ChatRequests;
import fixture.identity.AccessWebTest;
import fixture.realtime.RealtimeClient;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.transaction.support.TransactionTemplate;

@AccessWebTest
class StaleDeliveryIT {
    @LocalServerPort
    int port;

    @Autowired
    Envelopes frames;

    @Autowired
    FanoutPublisher fanout;

    @Autowired
    StringRedisTemplate redis;

    @Test
    void versionsAndRepeatedPosts(@Autowired TransactionTemplate tx) throws Exception {
        var user = new ChatRequests(port);
        var org = new WorkspaceId(UUID.fromString(RealtimeClient.createWorkspace(port, user.token)));
        var dm = new ConversationId(UUID.randomUUID());
        var id = UUID.randomUUID();
        var people = List.of(user.user);
        var now = Instant.now();
        var listener = new MessageEventsListener(frames, fanout);
        var post = new MessagePosted(id, dm, org, 1, 1, user.user, people, "initial", now);
        var edit = new MessageEdited(id, dm, org, 1, 2, people, "private", now);
        var delete = new MessageDeleted(id, dm, org, 1, 3, people, now);
        var key = "rt:mv:{" + id + "}";
        try (var socket = new RealtimeClient(port, RealtimeClient.ticket(port, user.token))) {
            socket.ready();
            listener.posted(post);
            listener.posted(post);
            try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
                var one = pool.submit(() -> listener.posted(post));
                var two = pool.submit(() -> listener.posted(post));
                one.get();
                two.get();
            }
            for (int i = 0; i < 4; i++)
                assertThat(socket.next("message.created").get("eventId").asString())
                        .isEqualTo(frames.posted(post).eventId().toString());
            assertThat(redis.hasKey(key)).isFalse();
            tx.executeWithoutResult(status -> {
                listener.edited(edit);
                status.setRollbackOnly();
            });
            listener.edited(edit);
            listener.posted(post);
            var change = socket.next("message.updated");
            listener.deleted(delete);
            listener.deleted(delete);
            listener.edited(edit);
            var tombstone = socket.next("message.deleted");
            assertThat(redis.getExpire(key)).isBetween(86390L, 86400L);
            redis.expire(key, Duration.ZERO);
            listener.edited(edit);
            var late = socket.next("message.updated");
            assertThat(late.get("eventId")).isEqualTo(change.get("eventId"));
            var retained = late.at("/data/message/version").asInt()
                            > tombstone.at("/data/message/version").asInt()
                    ? late
                    : tombstone;
            assertThat(retained.at("/data/message/deletedAt").isString()).isTrue();
            socket.quiet();
        }
    }

    @Test
    void exactPrivateReadMaximum() throws Exception {
        var user = new ChatRequests(port);
        var org = new WorkspaceId(UUID.fromString(RealtimeClient.createWorkspace(port, user.token)));
        var dm = new ConversationId(UUID.randomUUID());
        var listener = new ConversationEventsListener(frames, fanout, new GroupFrames(frames));
        long high = (1L << 53) + 2;
        try (var socket = new RealtimeClient(port, RealtimeClient.ticket(port, user.token))) {
            socket.ready();
            for (long seq : new long[] {7, 5, high, high + 1, Long.MAX_VALUE, high})
                listener.read(new ConversationRead(dm, org, user.user, seq));
            long position = 0;
            for (long seq : new long[] {7, high, high + 1, Long.MAX_VALUE}) {
                position =
                        socket.next("conversation.read").at("/data/lastReadSeq").asLong();
                assertThat(position).isEqualTo(seq);
            }
            var key = "rt:rd:{" + user.user.value() + "}:{" + dm.value() + "}";
            assertThat(redis.expire(key, Duration.ZERO)).isTrue();
            listener.read(new ConversationRead(dm, org, user.user, 7));
            var late = socket.next("conversation.read").at("/data/lastReadSeq").asLong();
            assertThat(late).isEqualTo(7);
            assertThat(Math.max(position, late)).isEqualTo(Long.MAX_VALUE);
            socket.quiet();
        }
    }

    @Test
    void repeatedRename() throws Exception {
        var user = new ChatRequests(port);
        var org = new WorkspaceId(UUID.fromString(RealtimeClient.createWorkspace(port, user.token)));
        var group = new ConversationId(UUID.randomUUID());
        var rename = new SystemMessage(
                UUID.randomUUID(), 2, SystemEventType.GROUP_RENAMED, user.user, List.of(), "New", Instant.now());
        var event = new GroupUpdated(group, org, "New", user.user, List.of(user.user), rename, 1);
        var listener = new GroupEventsListener(new GroupFrames(frames), fanout);
        try (var socket = new RealtimeClient(port, RealtimeClient.ticket(port, user.token))) {
            socket.ready();
            listener.updated(event);
            listener.updated(event);
            var message = socket.next("message.created");
            var update = socket.next("conversation.updated");
            assertThat(socket.next("message.created")).isEqualTo(message);
            assertThat(socket.next("conversation.updated")).isEqualTo(update);
            socket.quiet();
        }
    }
}
