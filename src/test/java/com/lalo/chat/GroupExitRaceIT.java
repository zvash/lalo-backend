package com.lalo.chat;

import static com.lalo.identity.spi.MembershipStatus.*;
import static com.lalo.identity.spi.OrganizationRole.*;
import static org.assertj.core.api.Assertions.*;

import com.lalo.chat.internal.group.GroupService;
import com.lalo.chat.internal.message.MessageService;
import com.lalo.shared.ApiException;
import com.lalo.shared.ConversationId;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.*;
import java.util.stream.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.*;
import org.springframework.beans.factory.annotation.Autowired;

@org.springframework.context.annotation.Import(ExitCleanupHold.class)
@org.springframework.test.context.bean.override.mockito.MockitoSpyBean(
        types = com.lalo.chat.internal.group.OrganizationExits.class)
class GroupExitRaceIT extends GroupFixture {
    @org.springframework.beans.factory.annotation.Autowired
    ExitCleanupHold hold;

    @org.junit.jupiter.api.BeforeEach
    void pauseExit() {
        hold.fail();
    }

    @org.junit.jupiter.api.AfterEach
    void finishExit() {
        hold.resume();
    }

    @Autowired
    GroupService groups;

    @Autowired
    MessageService messages;

    enum Operation {
        CREATE,
        ADD,
        SEND,
        REMOVE,
        LEAVE,
        RENAME
    }

    enum First {
        EXIT,
        EXIT_ROLLBACK,
        WRITE,
        WRITE_ROLLBACK
    }

    static Stream<Arguments> cases() {
        return Arrays.stream(Operation.values())
                .flatMap(op -> Arrays.stream(First.values()).flatMap(first -> Stream.of(true, false)
                        .flatMap(remove -> (EnumSet.of(Operation.CREATE, Operation.ADD, Operation.SEND)
                                                .contains(op)
                                        ? Stream.of(true, false)
                                        : Stream.of(true))
                                .map(caller -> Arguments.of(op, first, remove, caller)))));
    }

    UUID write(Operation op, UUID group) {
        var id = new ConversationId(group);
        switch (op) {
            case CREATE -> {
                return groups.create(org, a.user, "Race", List.of(b.user)).id();
            }
            case ADD -> groups.add(org, a.user, id, List.of(b.user));
            case SEND -> messages.send(org, a.user, id, key, "First");
            case REMOVE -> groups.remove(org, a.user, id, b.user);
            case LEAVE -> groups.leave(org, a.user, id);
            case RENAME -> groups.rename(org, a.user, id, "Changed");
        }
        return group;
    }

    @ParameterizedTest
    @MethodSource("cases")
    void exitOrder(Operation op, First first, boolean remove, boolean caller) throws Exception {
        var id = op == Operation.ADD ? createGroup(a, admin) : createGroup(a, b);
        var before = snapshot(id);
        var count = events.count(org);
        try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
            if (first == First.WRITE || first == First.WRITE_ROLLBACK) {
                var changed = new UUID[1];
                var waiting = tx.execute(status -> {
                    changed[0] = write(op, id);
                    var blocked = pool.submit(() -> exit(caller, remove));
                    awaitBlocked();
                    if (first == First.WRITE_ROLLBACK) status.setRollbackOnly();
                    return blocked;
                });
                waiting.get(10, TimeUnit.SECONDS);
                if (first == First.WRITE_ROLLBACK) {
                    assertThat(snapshot(id)).isEqualTo(before);
                    assertThat(events.count(org)).isEqualTo(count);
                    return;
                }
                if (op == Operation.SEND)
                    assertThat(events.posted(id).getFirst().participantIds()).contains(b.user);
                if (op == Operation.CREATE || op == Operation.ADD)
                    assertThat(owner.sql(
                                            "select count(*) from chat.conversation_member where conversation_id=? and user_id=? and status='ACTIVE'")
                                    .params(changed[0], caller ? a.user.value() : b.user.value())
                                    .query(Integer.class)
                                    .single())
                            .isOne();
                if (!caller) {
                    body(send(changed[0], UUID.randomUUID()), 201);
                    assertThat(events.posted(changed[0]).getLast().participantIds())
                            .doesNotContain(b.user);
                }
                if (op == Operation.CREATE || op == Operation.ADD) {
                    hold.resume();
                    assertThat(events.departures(changed[0])).hasSize(1);
                    if (op == Operation.CREATE)
                        assertThat(events.departures(id)).hasSize(1);
                }
            } else {
                var waiting = tx.execute(status -> {
                    exit(caller, remove);
                    var blocked = pool.submit(() -> {
                        try {
                            write(op, id);
                            return "OK";
                        } catch (ApiException failure) {
                            return failure.errorCode().code();
                        }
                    });
                    awaitBlocked();
                    if (first == First.EXIT_ROLLBACK) status.setRollbackOnly();
                    return blocked;
                });
                var result = waiting.get(10, TimeUnit.SECONDS);
                if (first == First.EXIT_ROLLBACK) {
                    assertThat(result).isEqualTo("OK");
                    return;
                }
                if (op == Operation.SEND && !caller) {
                    assertThat(result).isEqualTo("OK");
                    assertThat(events.posted(id).getFirst().participantIds()).containsExactly(a.user);
                } else {
                    assertThat(result).isEqualTo(caller ? "NOT_A_MEMBER" : "NOT_ACTIVE_MEMBERS");
                    assertThat(snapshot(id)).isEqualTo(before);
                    assertThat(events.count(org)).isEqualTo(count);
                }
            }
        }
    }

    @Test
    void independentGroups() {
        var first = createGroup(a, b);
        try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
            tx.executeWithoutResult(status -> {
                groups.rename(org, a.user, new ConversationId(first), "Lock");
                CompletableFuture.runAsync(
                                () -> {
                                    var second = createGroup(a, b);
                                    addPeople(a, second, admin);
                                },
                                pool)
                        .orTimeout(10, TimeUnit.SECONDS)
                        .join();
            });
        }
    }
}
