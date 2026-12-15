package com.lalo.chat;

import static com.lalo.identity.spi.MembershipStatus.*;
import static fixture.chat.ChatRequests.path;
import static org.assertj.core.api.Assertions.*;

import java.util.*;
import org.junit.jupiter.api.*;

@DisplayName("CHT-14: edit own messages")
class MessageEditIT extends SendFixture {
    @Test
    void edits() {
        var id = post(dm);
        var route = path(org) + dm;
        var before = body(b.get(route), 200);
        var edited = body(edit(id, "Updated"), 200);
        assertThat(edited.get("version").asInt()).isEqualTo(2);
        assertThat(body(send(dm, key), 200)).isEqualTo(edited);
        assertThat(body(edit(id, "Updated"), 200)).isEqualTo(edited);
        assertThat(events.edits(dm)).hasSize(1);
        assertThat(body(b.get(route + "/messages"), 200).at("/items/0")).isEqualTo(edited);
        var after = body(b.get(route), 200);
        for (var field : List.of("lastSeq", "lastMessageAt", "lastReadSeq", "unreadCount"))
            assertThat(after.get(field)).isEqualTo(before.get(field));
        assertThat(after.at("/lastMessage/text").asString()).isEqualTo("Updated");
        assertThat(after.at("/lastMessage/version").asInt()).isEqualTo(2);
        body(edit(id, "Third"), 200);
        assertThat(body(edit(id, "Fourth"), 200).get("version").asInt()).isEqualTo(4);
        assertThat(events.edits(dm)).extracting(e -> e.editedAt()).isSorted();
    }

    @Test
    void validation() {
        var id = post(dm);
        for (var text : List.of(" ", "x".repeat(10001))) problem(edit(id, text), 400, "VALIDATION_FAILED");
        problem(a.edit(org, dm, id, Map.of()), 400, "VALIDATION_FAILED");
        body(edit(id, "😀".repeat(10000)), 200);
        assertThat(body(edit(id, " hello\r\nthere "), 200).get("text").asString())
                .isEqualTo(" hello\nthere ");
        assertThat(problem(a.edit(org, dm, "bad", Map.of("text", "x")), 400, "VALIDATION_FAILED")
                        .at("/errors/0/field")
                        .asString())
                .isEqualTo("messageId");
    }

    @Test
    void authorization() {
        var id = post(dm);
        var data = Map.of("text", "Changed");
        problem(admin.edit(org, dm, id, data), 404, "CONVERSATION_NOT_FOUND");
        rows.put(org, b.user, com.lalo.identity.spi.OrganizationRole.ADMIN, ACTIVE);
        problem(b.edit(org, dm, id, data), 403, "FORBIDDEN");
        var group = group();
        var other = post(group);
        problem(b.edit(org, group, other, data), 403, "FORBIDDEN");
        problem(edit(other, "x"), 404, "MESSAGE_NOT_FOUND");
        problem(edit(UUID.randomUUID(), "x"), 404, "MESSAGE_NOT_FOUND");
        endParticipation(group);
        problem(a.edit(org, group, other, data), 404, "CONVERSATION_NOT_FOUND");
        system(id);
        problem(edit(id, "x"), 403, "FORBIDDEN");
        exit(true, false);
        problem(edit(id, "x"), 403, "NOT_A_MEMBER");
        assertThat(events.edits(dm)).isEmpty();
    }

    @Test
    @DisplayName("CHT-12: peer exit permits edits until deletion")
    void peerExit() {
        var id = post(dm);
        exit(false, false);
        body(edit(id, "Updated"), 200);
        assertThat(events.edits(dm).getFirst().participantIds()).containsExactly(a.user);
        owner.sql("update chat.message set deleted_at=now(),body=null where id=?")
                .param(id)
                .update();
        problem(edit(id, "other"), 409, "MESSAGE_DELETED");
    }

    @Test
    @DisplayName("CHT-13: edits and sends share quota")
    void quota() {
        var id = post(dm);
        for (int i = 0; i < 9; i++) body(edit(id, "edit" + i), 200);
        problem(send(dm, key), 429, "RATE_LIMITED");
        problem(a.edit(org, dm, "bad", Map.of()), 429, "RATE_LIMITED");
    }
}
