package com.lalo.chat;

import static fixture.chat.ChatRequests.path;
import static org.assertj.core.api.Assertions.*;
import static org.awaitility.Awaitility.await;

import java.util.*;
import org.junit.jupiter.api.Test;

@org.springframework.context.annotation.Import(ExitCleanupHold.class)
@org.springframework.test.context.bean.override.mockito.MockitoSpyBean(
        types = com.lalo.chat.internal.group.OrganizationExits.class)
class OrganizationExitPauseIT extends GroupFixture {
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

    @org.junit.jupiter.params.ParameterizedTest
    @org.junit.jupiter.params.provider.ValueSource(booleans = {false, true})
    void pending(boolean remove) throws Exception {
        var first = createGroup(a, b, admin);
        var second = createGroup(a, admin);
        addPeople(a, second, b);
        await().until(() -> hold.publications().findIncompletePublications().isEmpty());
        try (var socket =
                new fixture.realtime.RealtimeClient(port, fixture.realtime.RealtimeClient.ticket(port, b.token))) {
            socket.ready();
            exit(false, remove);
            socket.next("membership.removed");
            var before = snapshot(first);
            problem(b.send(org, first, Map.of("clientMessageId", key, "text", "Try")), 403, "NOT_A_MEMBER");
            assertThat(snapshot(first)).isEqualTo(before);
            for (var id : List.of(first, second)) {
                body(send(id, key), 201);
                assertThat(events.posted(id).getFirst().participantIds()).doesNotContain(b.user);
                assertThat(detail(a, id).get("memberCount").asInt()).isEqualTo(3);
                var row = body(a.get(path(org) + id + "/members"), 200)
                        .path("items")
                        .valueStream()
                        .filter(n -> n.path("userId")
                                .asString()
                                .equals(b.user.value().toString()))
                        .findFirst()
                        .orElseThrow();
                assertThat(row.path("status").asString()).isEqualTo("REMOVED");
                assertThat(row.path("displayName").isNull()).isTrue();
                body(rename(a, id, "New"), 200);
                assertThat(events.renames(id).getFirst().memberIds()).doesNotContain(b.user);
            }
            if (!remove) done(remove(a, second, b.user.value()));
            hold.resume();
            socket.quiet();
            for (var id : List.of(first, second)) {
                assertThat(events.departures(id)).hasSize(1);
                assertThat(events.departures(id).getFirst().reason().name())
                        .isEqualTo(!remove && id.equals(second) ? "REMOVED_BY_CREATOR" : "LEFT_ORGANIZATION");
            }
        }
    }

    @Test
    void creator() {
        var group = createGroup(a, b);
        var solo = createGroup(a, b);
        done(leave(b, solo));
        exit(true, true);
        problem(rename(a, group, "Try"), 403, "NOT_A_MEMBER");
        problem(remove(b, group, a.user.value()), 403, "NOT_GROUP_CREATOR");
        body(b.send(org, group, Map.of("clientMessageId", key, "text", "Send")), 201);
        hold.resume();
        assertThat(events.departures(group).getFirst().newCreatorId()).isEqualTo(b.user);
        assertThat(events.departures(solo).getLast().memberCount()).isZero();
    }
}
