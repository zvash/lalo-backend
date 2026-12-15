package com.lalo.chat;

import static com.lalo.identity.spi.MembershipStatus.*;
import static fixture.chat.ChatRequests.path;
import static org.assertj.core.api.Assertions.*;
import static org.awaitility.Awaitility.await;

import java.time.Instant;
import java.util.*;
import org.junit.jupiter.api.*;

@DisplayName("CHT-15: delete own messages")
class MessageDeleteIT extends SendFixture {
    @Test
    @DisplayName("CHT-21: deletion keeps the sequence and removes live text")
    void deleteText() {
        var canary = "private-" + key;
        var posted = body(a.send(org, dm, Map.of("clientMessageId", key, "text", canary)), 201);
        var id = UUID.fromString(posted.get("id").asString());
        var deleted = body(delete(id), 200);
        assertThat(deleted.get("version").asInt()).isEqualTo(2);
        assertThat(deleted.get("seq")).isEqualTo(posted.get("seq"));
        assertThat(deleted.get("text").isNull()).isTrue();
        assertThat(deleted.get("deletedAt").isString()).isTrue();
        assertThat(body(delete(id), 200)).isEqualTo(deleted);
        assertThat(body(send(dm, key), 200)).isEqualTo(deleted);
        assertThat(events.deletes(dm)).hasSize(1);
        assertThat(events.deletes(dm).toString()).doesNotContain(canary);
        assertThat(owner.sql("select body is null from chat.message where id=?")
                        .param(id)
                        .query(Boolean.class)
                        .single())
                .isTrue();
        assertThat(owner.sql("select count(*) from chat.message where body like ?")
                        .param("%" + canary + "%")
                        .query(Long.class)
                        .single())
                .isZero();
        assertThat(owner.sql("select count(*) from modulith.event_publication where serialized_event like ?")
                        .param("%" + canary + "%")
                        .query(Long.class)
                        .single())
                .isZero();
        var route = path(org) + dm;
        assertThat(body(b.get(route + "/messages"), 200).at("/items/0")).isEqualTo(deleted);
        var view = body(b.get(route), 200);
        assertThat(view.get("unreadCount").asLong()).isOne();
        assertThat(view.get("lastSeq").asLong()).isOne();
        var preview = view.get("lastMessage");
        assertThat(preview.get("text").isNull()).isTrue();
        assertThat(preview.get("textTruncated").asBoolean()).isFalse();
        assertThat(preview.get("version").asInt()).isEqualTo(2);
        assertThat(preview.get("deletedAt")).isEqualTo(deleted.get("deletedAt"));
        problem(b.edit(org, dm, id, Map.of("text", "x")), 403, "FORBIDDEN");
        assertThat(body(send(dm, UUID.randomUUID()), 201).get("seq").asLong()).isEqualTo(2);
    }

    @Test
    void afterExit() {
        var id = post(dm);
        var edit = body(edit(id, "Updated"), 200);
        exit(false, false);
        var deleted = body(delete(id), 200);
        assertThat(deleted.get("editedAt")).isEqualTo(edit.get("editedAt"));
        assertThat(Instant.parse(deleted.get("deletedAt").asString()))
                .isAfterOrEqualTo(Instant.parse(edit.get("editedAt").asString()));
        assertThat(deleted.get("version").asInt()).isEqualTo(3);
        assertThat(events.deletes(dm).getFirst().participantIds()).containsExactly(a.user);
    }

    @Test
    void access() {
        var id = post(dm);
        problem(b.deleteMessage(org, dm, id), 403, "FORBIDDEN");
        problem(admin.deleteMessage(org, dm, id), 404, "CONVERSATION_NOT_FOUND");
        problem(delete(UUID.randomUUID()), 404, "MESSAGE_NOT_FOUND");
        problem(a.deleteMessage(org, dm, "bad"), 400, "VALIDATION_FAILED");
        var g = group();
        var other = post(g);
        problem(delete(other), 404, "MESSAGE_NOT_FOUND");
        endParticipation(g);
        problem(a.deleteMessage(org, g, other), 404, "CONVERSATION_NOT_FOUND");
        system(id);
        problem(delete(id), 403, "FORBIDDEN");
        exit(true, true);
        problem(delete(id), 403, "NOT_A_MEMBER");
        assertThat(events.deletes(dm)).isEmpty();
    }

    @Test
    @DisplayName("CHT-13: mixed message changes share a limit")
    void mixed() {
        var id = post(dm);
        for (int i = 0; i < 8; i++) body(edit(id, "edit" + i), 200);
        var tombstone = body(delete(id), 200);
        var denied = delete(id);
        problem(denied, 429, "RATE_LIMITED");
        assertThat(denied.getHeaders().getFirst("Retry-After")).isEqualTo("1");
        await().atMost(java.time.Duration.ofSeconds(3))
                .untilAsserted(() -> assertThat(body(delete(id), 200)).isEqualTo(tombstone));
        assertThat(events.deletes(dm)).hasSize(1);
    }
}
