package com.lalo.chat;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.lalo.chat.internal.message.MessageService;
import com.lalo.organizations.internal.membership.MembershipService;
import com.lalo.shared.ConversationId;
import fixture.db.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.stream.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.support.TransactionTemplate;

class SendConcurrencyIT extends HighQuotaSendFixture {
    @Autowired
    TransactionTemplate tx;

    @Autowired
    MembershipService memberships;

    @Autowired
    MessageService messages;

    @Test
    void fiftySendsUnderContention() throws Exception {
        try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
            var replies = new ArrayList<Future<ResponseEntity<String>>>();
            new OwnerJdbc(db).rollback(jdbc -> {
                jdbc.sql("select id from chat.conversation where id=? for update")
                        .param(dm)
                        .query(UUID.class)
                        .single();
                replies.addAll(start(pool, 50, false));
                await().until(() -> LockWaits.count(db) == 6);
            });
            checkCreated(replies, 0);
        }
    }

    @Test
    void repeatedRaces() throws Exception {
        try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
            for (int i = 0; i < 5; i++) checkCreated(start(pool, 20, false), i * 20);
        }
    }

    @Test
    void parallelRetry() throws Exception {
        try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
            var replies = start(pool, 10, true);
            int created = 0;
            var results = new HashSet<String>();
            for (var future : replies) {
                var reply = future.get(30, TimeUnit.SECONDS);
                boolean winner = reply.getStatusCode().value() == 201;
                if (winner) created++;
                results.add(body(reply, winner ? 201 : 200).toString());
            }
            assertThat(created).isOne();
            assertThat(results).hasSize(1);
            stored(1);
        }
    }

    private List<Future<ResponseEntity<String>>> start(ExecutorService pool, int count, boolean retry) {
        var barrier = new CyclicBarrier(count);
        var replies = new ArrayList<Future<ResponseEntity<String>>>();
        for (int i = 0; i < count; i++) {
            var caller = retry || i % 2 == 0 ? a : b;
            var data = Map.of("clientMessageId", retry ? key : UUID.randomUUID(), "text", "Parallel");
            replies.add(pool.submit(() -> {
                barrier.await(10, TimeUnit.SECONDS);
                return caller.send(org, dm, data);
            }));
        }
        return replies;
    }

    private void checkCreated(List<Future<ResponseEntity<String>>> replies, int previous) throws Exception {
        var seq = new ArrayList<Integer>();
        for (var reply : replies)
            seq.add(body(reply.get(30, TimeUnit.SECONDS), 201).get("seq").asInt());
        int count = previous + replies.size();
        assertThat(seq)
                .containsExactlyInAnyOrderElementsOf(
                        IntStream.rangeClosed(previous + 1, count).boxed().toList());
        stored(count);
    }

    private void stored(int count) {
        assertThat(events.posted(dm)).hasSize(count);
        assertThat(owner.sql("""
            select c.last_seq = :count and
                (select count(*) from chat.message where conversation_id=c.id) = :count and
                not exists (select from chat.message m join chat.message n
                    on n.conversation_id=m.conversation_id and n.seq=m.seq+1
                    where m.conversation_id=c.id and n.created_at<m.created_at) and
                (select bool_and(p.last_read_seq=coalesce((select max(seq) from chat.message
                    where conversation_id=c.id and sender_id=p.user_id),0))
                 from chat.conversation_member p where p.conversation_id=c.id)
            from chat.conversation c where c.id=:id
            """)
                        .param("id", dm)
                        .param("count", count)
                        .query(Boolean.class)
                        .single())
                .isTrue();
    }

    enum Order {
        CONVERSATION_BLOCKED,
        EXIT_COMMITS,
        EXIT_ROLLS_BACK,
        SEND_COMMITS,
        SEND_ROLLS_BACK
    }

    static Stream<Arguments> races() {
        return Arrays.stream(Order.values())
                .flatMap(order -> Stream.of(
                        Arguments.of(order, true, true),
                        Arguments.of(order, true, false),
                        Arguments.of(order, false, true),
                        Arguments.of(order, false, false)));
    }

    private void exit(boolean sender, boolean remove) {
        var target = sender ? a.user : b.user;
        if (remove) memberships.remove(admin.user, org, target);
        else memberships.leave(target, org);
    }

    private void awaitBlocked() {
        await().pollInSameThread()
                .until(() -> rows.jdbc().sql("""
            select exists(select from pg_stat_activity where pg_backend_pid()=any(pg_blocking_pids(pid)))
            """).query(Boolean.class).single());
    }

    @ParameterizedTest
    @MethodSource("races")
    void exitAndSend(Order order, boolean sender, boolean remove) throws Exception {
        var original = body(send(dm, key), 201);
        var before = snapshot(dm);
        try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
            if (order == Order.SEND_COMMITS || order == Order.SEND_ROLLS_BACK) {
                var other = open(admin);
                var waiting = tx.execute(status -> {
                    messages.send(org, a.user, new ConversationId(dm), UUID.randomUUID(), "Second");
                    body(send(other, UUID.randomUUID()), 201);
                    var future = pool.submit(() -> exit(sender, remove));
                    awaitBlocked();
                    if (order == Order.SEND_ROLLS_BACK) status.setRollbackOnly();
                    return future;
                });
                waiting.get(10, TimeUnit.SECONDS);
                if (order == Order.SEND_COMMITS) stored(2);
                else assertThat(snapshot(dm)).isEqualTo(before);
            } else {
                var waiting = tx.execute(status -> {
                    if (order == Order.CONVERSATION_BLOCKED) {
                        scopeAndLock();
                    } else {
                        exit(sender, remove);
                        if (order == Order.EXIT_ROLLS_BACK) status.setRollbackOnly();
                    }
                    var future = pool.submit(() -> send(dm, UUID.randomUUID()));
                    awaitBlocked();
                    if (order == Order.CONVERSATION_BLOCKED)
                        CompletableFuture.runAsync(() -> exit(sender, remove), pool)
                                .orTimeout(10, TimeUnit.SECONDS)
                                .join();
                    return future;
                });
                var reply = waiting.get(10, TimeUnit.SECONDS);
                if (order == Order.EXIT_ROLLS_BACK) {
                    body(reply, 201);
                    stored(2);
                    return;
                }
                problem(reply, sender ? 403 : 409, sender ? "NOT_A_MEMBER" : "PARTICIPANT_NOT_ACTIVE");
                assertThat(snapshot(dm)).isEqualTo(before);
            }
        }
        var after = snapshot(dm);
        problem(send(dm, UUID.randomUUID()), sender ? 403 : 409, sender ? "NOT_A_MEMBER" : "PARTICIPANT_NOT_ACTIVE");
        assertThat(snapshot(dm)).isEqualTo(after);
        if (sender) problem(send(dm, key), 403, "NOT_A_MEMBER");
        else assertThat(body(send(dm, key), 200)).isEqualTo(original);
        assertThat(snapshot(dm)).isEqualTo(after);
    }

    @Autowired
    com.lalo.chat.internal.store.OrgScope scope;

    @Autowired
    com.lalo.chat.internal.store.ConversationLock lock;

    void scopeAndLock() {
        scope.enter(org);
        lock.lock(org, new ConversationId(dm)).orElseThrow();
    }

    @Test
    void rollbackReusesSequence() {
        var before = snapshot(dm);
        tx.executeWithoutResult(status -> {
            messages.send(org, a.user, new ConversationId(dm), key, "Rolled back");
            status.setRollbackOnly();
        });
        assertThat(snapshot(dm)).isEqualTo(before);
        assertThat(body(send(dm, key), 201).get("seq").asLong()).isOne();
        stored(1);
    }

    @Test
    void excludeExitedGroupMemberBeforeCleanup() {
        var id = group();
        exit(false, false);
        problem(b.send(org, id, Map.of("clientMessageId", key, "text", "Private message")), 403, "NOT_A_MEMBER");
        body(send(id, key), 201);
        assertThat(events.posted(id)).singleElement().satisfies(e -> assertThat(e.participantIds())
                .containsExactly(a.user));
    }
}
