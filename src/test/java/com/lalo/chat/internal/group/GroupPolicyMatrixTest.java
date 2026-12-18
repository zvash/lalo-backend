package com.lalo.chat.internal.group;

import static com.lalo.chat.internal.group.GroupPolicy.Decision.*;
import static org.assertj.core.api.Assertions.*;

import com.lalo.chat.events.*;
import com.lalo.shared.*;
import java.util.*;
import java.util.stream.Stream;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.*;

class GroupPolicyMatrixTest {
    static Stream<Arguments> matrix() {
        var rows = Map.of(
                GroupAction.READ,
                ALLOWED,
                GroupAction.SEND,
                ALLOWED,
                GroupAction.CHANGE_OWN_MESSAGE,
                ALLOWED,
                GroupAction.ADD,
                ALLOWED,
                GroupAction.LEAVE,
                ALLOWED,
                GroupAction.REMOVE,
                NOT_GROUP_CREATOR,
                GroupAction.RENAME,
                NOT_GROUP_CREATOR,
                GroupAction.ADD_BACK_REMOVED,
                REMOVED_BY_CREATOR);
        assertThat(rows.keySet()).containsExactlyInAnyOrder(GroupAction.values());
        assertThat(GroupRole.values()).hasSize(2);
        return rows.entrySet().stream()
                .flatMap(e -> Stream.of(
                        Arguments.of(e.getKey(), GroupRole.CREATOR, ALLOWED),
                        Arguments.of(e.getKey(), GroupRole.MEMBER, e.getValue()),
                        Arguments.of(e.getKey(), null, HIDDEN)));
    }

    @ParameterizedTest(name = "GRP-07/11/15/19 {0} {1} {2}")
    @MethodSource("matrix")
    void rights(GroupAction action, GroupRole role, GroupPolicy.Decision expected) {
        assertThat(GroupPolicy.decide(action, role)).isEqualTo(expected);
    }

    static void check(Class<?> type) {
        for (var method : type.getDeclaredMethods())
            if (!method.isSynthetic())
                assertThat(method.getParameterTypes()).containsExactly(GroupAction.class, GroupRole.class);
    }

    interface Bad {
        void decide(GroupAction a, GroupRole r, com.lalo.identity.Permission p);
    }

    @Test
    void noOrganizationRights() {
        check(GroupPolicy.class);
        assertThatThrownBy(() -> check(Bad.class)).isInstanceOf(AssertionError.class);
    }
}
