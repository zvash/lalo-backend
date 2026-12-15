package com.lalo.chat;

import static com.lalo.identity.spi.MembershipStatus.*;
import static fixture.chat.ChatRequests.path;
import static org.assertj.core.api.Assertions.*;

import com.lalo.chat.internal.conversation.ReadStateService;
import com.lalo.shared.ConversationId;
import fixture.chat.ChatRows;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.*;
import org.springframework.beans.factory.annotation.Autowired;
import tools.jackson.databind.JsonNode;

@DisplayName("CHT-11: private forward-only read state")
class ReadStateIT extends SendFixture {
    @Autowired
    ReadStateService reads;

    JsonNode mark(long n) {
        return body(b.read(org, dm, Map.of("lastReadSeq", n)), 200);
    }

    String version() {
        return owner.sql("select xmin::text from chat.conversation_member where user_id=? and conversation_id=?")
                .params(b.user.value(), dm)
                .query(String.class)
                .single();
    }

    @Test
    void advance() {
        for (int i = 0; i < 5; i++) body(send(dm, UUID.randomUUID()), 201);
        var route = path(org) + dm;
        var mine = body(a.get(route), 200);
        body(b.get(route + "/messages"), 200);
        assertThat(mark(0).get("unreadCount").asLong()).isEqualTo(5);
        var view = mark(3);
        assertThat(view.get("unreadCount").asLong()).isEqualTo(2);
        assertThat(body(b.get(route), 200)).isEqualTo(view);
        assertThat(body(b.get(path(org).replaceAll("/$", "")), 200).at("/items/0"))
                .isEqualTo(view);
        var before = version();
        assertThat(mark(2)).isEqualTo(view);
        assertThat(mark(3)).isEqualTo(view);
        assertThat(version()).isEqualTo(before);
        assertThat(events.reads(dm)).hasSize(1);
        assertThat(body(a.get(route), 200)).isEqualTo(mine);
        exit(true, false);
        assertThat(mark(Long.MAX_VALUE).get("lastReadSeq").asLong()).isEqualTo(5);
        assertThat(events.reads(dm)).hasSize(2);
    }

    @Test
    void parallel() throws Exception {
        new ChatRows(db).messages(org, new ConversationId(dm), a.user, 20);
        try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
            var tasks = new ArrayList<Future<JsonNode>>();
            for (int i = 1; i <= 20; i++) {
                int n = i;
                tasks.add(pool.submit(() -> mark(n)));
            }
            for (var f : tasks) f.get();
        }
        assertThat(mark(0).get("lastReadSeq").asLong()).isEqualTo(20);
        assertThat(events.reads(dm))
                .extracting(e -> e.lastReadSeq())
                .doesNotHaveDuplicates()
                .contains(20L);
    }

    @Test
    void invalid() {
        for (String value : List.of("null", "-1", "1.5", "\"3\"", "9223372036854775808")) {
            var error = problem(b.read(org, dm, "{\"lastReadSeq\":" + value + "}"), 400, "VALIDATION_FAILED");
            assertThat(error.at("/errors/0/field").asString()).isEqualTo("lastReadSeq");
            assertThat(error.at("/errors/0/reason").asString())
                    .isEqualTo(value.equals("null") ? "NOT_NULL" : value.equals("-1") ? "MIN" : "INVALID_FORMAT");
        }
        problem(b.read(org, dm, Map.of()), 400, "VALIDATION_FAILED");
        problem(b.read(org, "bad", Map.of("lastReadSeq", 1)), 400, "VALIDATION_FAILED");
        problem(admin.read(org, dm, Map.of("lastReadSeq", 1)), 404, "CONVERSATION_NOT_FOUND");
        for (boolean closed : List.of(true, false))
            problem(
                    b.read(
                            org,
                            new ChatRows(db).group(org, b.user, closed, true).value(),
                            Map.of("lastReadSeq", 1)),
                    404,
                    "CONVERSATION_NOT_FOUND");
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void exitFirst(boolean remove) throws Exception {
        try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
            var future = tx.execute(status -> {
                exit(false, remove);
                var pending = pool.submit(() -> b.read(org, dm, Map.of("lastReadSeq", 0)));
                awaitBlocked();
                return pending;
            });
            problem(future.get(), 403, "NOT_A_MEMBER");
            assertThat(events.reads(dm)).isEmpty();
        }
    }

    @ParameterizedTest
    @CsvSource({"true,true", "false,true", "true,false", "false,false"})
    void readerFirst(boolean remove, boolean rollback) throws Exception {
        body(send(dm, key), 201);
        try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
            var future = tx.execute(status -> {
                reads.markRead(org, b.user, new ConversationId(dm), 1);
                var pending = pool.submit(() -> exit(false, remove));
                awaitBlocked();
                if (rollback) status.setRollbackOnly();
                return pending;
            });
            future.get();
            assertThat(events.reads(dm)).hasSize(rollback ? 0 : 1);
        }
    }

    @Test
    void participationEndsDuringWait() throws Exception {
        var id = group();
        try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
            var future = tx.execute(status -> {
                scope.enter(org);
                lock.lock(org, new ConversationId(id)).orElseThrow();
                var pending = pool.submit(() -> a.read(org, id, Map.of("lastReadSeq", 0)));
                awaitBlocked();
                rows.jdbc()
                        .sql(
                                "update chat.conversation_member set status='ENDED',ended_at=now(),end_reason='LEFT',ended_by=user_id where org_id=? and conversation_id=? and user_id=?")
                        .params(org.value(), id, a.user.value())
                        .update();
                return pending;
            });
            problem(future.get(), 404, "CONVERSATION_NOT_FOUND");
            assertThat(events.reads(id)).isEmpty();
        }
    }

    @Autowired
    com.lalo.chat.internal.store.OrgScope scope;

    @Autowired
    com.lalo.chat.internal.store.ConversationLock lock;
}
