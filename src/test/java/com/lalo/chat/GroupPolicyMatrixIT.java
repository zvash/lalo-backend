package com.lalo.chat;

import static com.lalo.identity.spi.MembershipStatus.*;
import static com.lalo.identity.spi.OrganizationRole.*;
import static fixture.chat.ChatRequests.path;
import static org.assertj.core.api.Assertions.*;

import com.lalo.identity.spi.OrganizationRole;
import fixture.chat.ChatRequests;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.*;
import org.springframework.http.ResponseEntity;

class GroupPolicyMatrixIT extends GroupFixture {
    enum Action {
        DETAIL,
        HISTORY,
        MEMBERS,
        SEND,
        EDIT,
        DELETE,
        ADD,
        RESTORE,
        REMOVE,
        RENAME,
        LEAVE
    }

    enum Role {
        CREATOR,
        PARTICIPANT,
        NEVER,
        LEFT_GROUP,
        REMOVED_GROUP
    }

    static Stream<Arguments> matrix() {
        return Arrays.stream(OrganizationRole.values()).flatMap(orgRole -> Arrays.stream(Role.values())
                .flatMap(role -> Arrays.stream(Action.values()).map(action -> Arguments.of(orgRole, role, action))));
    }

    ResponseEntity<String> request(Action action, UUID id, UUID mid, ChatRequests target) {
        var url = path(org) + id;
        return switch (action) {
            case DETAIL -> a.get(url);
            case HISTORY -> a.get(url + "/messages");
            case MEMBERS -> a.get(url + "/members");
            case SEND -> send(id, UUID.randomUUID());
            case EDIT -> a.edit(org, id, mid, Map.of("text", "Changed"));
            case DELETE -> a.deleteMessage(org, id, mid);
            case ADD, RESTORE -> add(a, id, UUID.randomUUID(), List.of(target.user.value()));
            case REMOVE -> remove(a, id, target.user.value());
            case RENAME -> rename(a, id, "Changed");
            case LEAVE -> leave(a, id);
        };
    }

    @ParameterizedTest
    @MethodSource("matrix")
    void rights(OrganizationRole orgRole, Role role, Action action) {
        rows.put(org, a.user, orgRole, ACTIVE);
        var creator = role == Role.CREATOR ? a : b;
        var target = member();
        var initial = new ArrayList<>(List.of(admin));
        if (role != Role.CREATOR && role != Role.NEVER) initial.add(a);
        if (action == Action.REMOVE || action == Action.RESTORE) initial.add(target);
        var id = createGroup(creator, initial.toArray(ChatRequests[]::new));
        var mid = role == Role.NEVER ? UUID.randomUUID() : post(id);
        if (action == Action.RESTORE) done(remove(creator, id, target.user.value()));
        if (role == Role.LEFT_GROUP) done(leave(a, id));
        if (role == Role.REMOVED_GROUP) done(remove(creator, id, a.user.value()));
        var before = snapshot(id);
        var reply = request(action, id, mid, target);
        if (role != Role.CREATOR && role != Role.PARTICIPANT) {
            var denied = problem(reply, 404, "CONVERSATION_NOT_FOUND");
            assertThat(denied)
                    .isEqualTo(problem(request(action, UUID.randomUUID(), mid, target), 404, "CONVERSATION_NOT_FOUND"));
        } else if (role == Role.PARTICIPANT
                && EnumSet.of(Action.RESTORE, Action.REMOVE, Action.RENAME).contains(action)) {
            problem(reply, 403, action == Action.RESTORE ? "REMOVED_BY_CREATOR" : "NOT_GROUP_CREATOR");
        } else {
            assertThat(reply.getStatusCode().value())
                    .as(reply.getBody())
                    .isEqualTo(
                            switch (action) {
                                case SEND -> 201;
                                case REMOVE, LEAVE -> 204;
                                default -> 200;
                            });
            return;
        }
        assertThat(snapshot(id)).isEqualTo(before);
    }
}
