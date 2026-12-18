package com.lalo.chat;

import static com.lalo.identity.spi.MembershipStatus.*;
import static com.lalo.identity.spi.OrganizationRole.*;
import static org.assertj.core.api.Assertions.*;

import com.lalo.chat.events.*;
import com.lalo.shared.*;
import java.util.*;
import org.junit.jupiter.api.*;
import org.springframework.http.*;

class GroupRenameIT extends GroupFixture {
    @Test
    void creator() {
        var id = createGroup(a, b, admin);
        var before = snapshot(id);
        for (var caller : List.of(admin, b)) problem(rename(caller, id, "Team"), 403, "NOT_GROUP_CREATOR");
        problem(rename(member(), id, "Team"), 404, "CONVERSATION_NOT_FOUND");
        problem(rename(a, dm, "Team"), 409, "NOT_A_GROUP");
        for (var name : List.of(" ", "a\u2028b", "😀".repeat(81)))
            problem(rename(a, id, name), 400, "VALIDATION_FAILED");
        assertThat(snapshot(id)).isEqualTo(before);
        var newName = "سلام" + "😀".repeat(76);
        var view = body(rename(a, id, " " + newName + " "), 200);
        assertThat(view.get("name").asString()).isEqualTo(newName);
        assertThat(view.at("/lastMessage/system/type").asString()).isEqualTo("groupRenamed");
        assertThat(history(b, id).at("/1/system/name").asString()).isEqualTo(newName);
        assertThat(detail(b, id).get("unreadCount").asInt()).isEqualTo(2);
        assertThat(view.get("lastReadSeq").asInt()).isEqualTo(2);
        assertThat(owner.sql(
                                "select updated_at=last_message_at and updated_at>created_at from chat.conversation where id=?")
                        .param(id)
                        .query(Boolean.class)
                        .single())
                .isTrue();
        var changed = snapshot(id);
        assertThat(body(rename(a, id, newName), 200)).isEqualTo(view);
        assertThat(snapshot(id)).isEqualTo(changed);
        assertThat(events.renames(id)).singleElement().satisfies(e -> {
            assertThat(e.name()).isEqualTo(newName);
            assertThat(e.toString()).doesNotContain(newName);
        });
        assertThat(events.reads(id)).isEmpty();
    }
}
