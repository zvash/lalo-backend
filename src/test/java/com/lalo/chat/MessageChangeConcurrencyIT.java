package com.lalo.chat;

import static com.lalo.identity.spi.MembershipStatus.*;
import static org.assertj.core.api.Assertions.*;
import static org.awaitility.Awaitility.await;

import com.lalo.chat.internal.message.MessageChangeService;
import com.lalo.shared.ConversationId;
import fixture.db.*;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.*;
import org.springframework.beans.factory.annotation.Autowired;
import tools.jackson.databind.JsonNode;

@DisplayName("CHT-14: serialized changes")
class MessageChangeConcurrencyIT extends HighQuotaSendFixture {
    @Autowired
    MessageChangeService changes;

    @Test
    void parallelEdits() throws Exception {
        var id = post(dm);
        try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
            var results = new ArrayList<Future<JsonNode>>();
            new OwnerJdbc(db).rollback(jdbc -> {
                jdbc.sql("select id from chat.conversation where id=? for update")
                        .param(dm)
                        .query(UUID.class)
                        .single();
                for (int i = 0; i < 10; i++) {
                    var text = "edit" + i;
                    results.add(pool.submit(() -> body(edit(id, text), 200)));
                }
                await().until(() -> LockWaits.count(db) == 6);
            });
            var versions = new TreeMap<Integer, JsonNode>();
            for (var future : results) {
                var msg = future.get();
                versions.put(msg.get("version").asInt(), msg);
            }
            assertThat(versions.keySet()).containsExactly(2, 3, 4, 5, 6, 7, 8, 9, 10, 11);
            assertThat(body(send(dm, key), 200)).isEqualTo(versions.get(11));
            assertThat(events.edits(dm))
                    .extracting(e -> e.version())
                    .containsExactlyInAnyOrderElementsOf(versions.keySet());
            var send = pool.submit(() -> body(send(dm, UUID.randomUUID()), 201));
            body(edit(id, "last"), 200);
            assertThat(send.get().get("seq").asLong()).isEqualTo(2);
        }
    }

    @ParameterizedTest
    @CsvSource({"true,true", "false,true", "true,false", "false,false"})
    void exitFirst(boolean remove, boolean deleting) throws Exception {
        var id = post(dm);
        var before = snapshot(dm);
        try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
            var future = tx.execute(status -> {
                exit(true, remove);
                var pending = pool.submit(() -> deleting ? delete(id) : edit(id, "New"));
                awaitBlocked();
                return pending;
            });
            problem(future.get(), 403, "NOT_A_MEMBER");
            assertThat(snapshot(dm)).isEqualTo(before);
            assertThat(events.edits(dm)).isEmpty();
            assertThat(events.deletes(dm)).isEmpty();
        }
    }

    @ParameterizedTest
    @CsvSource({
        "true,true,true",
        "true,true,false",
        "true,false,true",
        "true,false,false",
        "false,true,true",
        "false,true,false",
        "false,false,true",
        "false,false,false"
    })
    void changeFirst(boolean remove, boolean rollback, boolean deleting) throws Exception {
        var id = post(dm);
        try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
            var future = tx.execute(status -> {
                if (deleting) changes.delete(org, a.user, new ConversationId(dm), id);
                else changes.edit(org, a.user, new ConversationId(dm), id, "New");
                var pending = pool.submit(() -> exit(true, remove));
                awaitBlocked();
                if (rollback) status.setRollbackOnly();
                return pending;
            });
            future.get();
            assertThat(events.edits(dm)).hasSize(rollback || deleting ? 0 : 1);
            assertThat(events.deletes(dm)).hasSize(rollback || !deleting ? 0 : 1);
        }
    }

    @Test
    void simultaneousDeletes() throws Exception {
        var id = post(dm);
        try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
            var barrier = new CyclicBarrier(10);
            var tasks = new ArrayList<Future<JsonNode>>();
            for (int i = 0; i < 10; i++)
                tasks.add(pool.submit(() -> {
                    barrier.await();
                    return body(delete(id), 200);
                }));
            var tombstone = tasks.getFirst().get();
            assertThat(tombstone.get("version").asInt()).isEqualTo(2);
            for (var task : tasks) assertThat(task.get()).isEqualTo(tombstone);
            assertThat(events.deletes(dm)).hasSize(1);
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void competingChanges(boolean editWins) throws Exception {
        var id = post(dm);
        try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
            var pending = tx.execute(status -> {
                if (editWins) changes.edit(org, a.user, new ConversationId(dm), id, "Changed");
                else changes.delete(org, a.user, new ConversationId(dm), id);
                var future = pool.submit(() -> editWins ? delete(id) : edit(id, "Changed"));
                awaitBlocked();
                return future;
            });
            if (editWins)
                assertThat(body(pending.get(), 200).get("version").asInt()).isEqualTo(3);
            else problem(pending.get(), 409, "MESSAGE_DELETED");
            assertThat(events.deletes(dm)).hasSize(1);
            assertThat(body(send(dm, key), 200).get("text").isNull()).isTrue();
        }
    }
}
