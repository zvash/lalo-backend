package com.lalo.chat.internal.group;

import static org.assertj.core.api.Assertions.*;

import com.lalo.chat.events.*;
import com.lalo.shared.*;
import java.util.*;
import org.junit.jupiter.api.*;

class SystemEventsTests {
    @Test
    void roundTrip() {
        var id = new UserId(UUID.randomUUID());
        var types = new ArrayList<String>();
        for (var type : SystemEventType.values()) {
            var event = new SystemEvent(type, id, List.of(id), type == SystemEventType.GROUP_RENAMED ? "hidden" : null);
            types.add(event.apiType());
            var raw = SystemEvents.write(event);
            assertThat(raw).doesNotContain("value");
            assertThat(SystemEvents.read(raw)).isEqualTo(event);
            assertThat(event.toString()).doesNotContain("hidden");
        }
        assertThat(types)
                .containsExactly(
                        "groupCreated",
                        "membersAdded",
                        "memberRemoved",
                        "memberLeft",
                        "memberLeftOrganization",
                        "creatorChanged",
                        "groupRenamed");
    }

    @Test
    void corrupt() {
        for (var raw : List.of("""
{"type":"UNKNOWN","actorId":null,"userIds":[]}
""", """
{"type":"MEMBERS_ADDED","actorId":null}
""")) assertThatIllegalStateException().isThrownBy(() -> SystemEvents.read(raw));
    }
}
