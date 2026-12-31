package comms.chat;

import static comms.identity.spi.MembershipStatus.*;
import static comms.identity.spi.OrganizationRole.*;
import static org.assertj.core.api.Assertions.assertThat;

import fixture.chat.ChatRequests;
import java.time.Instant;
import java.util.*;
import org.junit.jupiter.api.Test;

class SendMessageIT extends SendFixture {
    @Test
    void sendAndRetryKeepReadPositionsPrivate() {
        String raw = "  *Hey*\r\n\t e\u0001\u0301\u2028👩‍💻 سلام  ";
        String expected = "  *Hey*\n\t é\u2028👩‍💻 سلام  ";
        var message = body(a.send(org, dm, Map.of("clientMessageId", key, "text", raw)), 201);
        assertThat(message.propertyNames())
                .containsExactlyInAnyOrder(
                        "id",
                        "kind",
                        "seq",
                        "senderId",
                        "clientMessageId",
                        "text",
                        "version",
                        "createdAt",
                        "editedAt",
                        "system",
                        "deletedAt");
        assertThat(message.get("kind").asString()).isEqualTo("USER");
        assertThat(message.get("seq").asLong()).isOne();
        assertThat(message.get("version").asInt()).isOne();
        assertThat(message.get("text").asString()).isEqualTo(expected);
        assertThat(message.get("senderId").asString()).isEqualTo(a.user.value().toString());
        assertThat(message.get("clientMessageId").asString()).isEqualTo(key.toString());
        assertThat(message.get("editedAt").isNull()).isTrue();
        assertThat(message.get("deletedAt").isNull()).isTrue();
        var time = Instant.parse(message.get("createdAt").asString());
        assertThat(owner.sql("""
            select m.created_at from chat.message m join chat.conversation c on c.id=m.conversation_id
            where c.id=? and m.id=? and m.body=? and m.created_at=c.last_message_at and m.seq=c.last_seq
            """)
                        .params(dm, UUID.fromString(message.get("id").asString()), expected)
                        .query(Instant.class)
                        .single())
                .isEqualTo(time);
        var before = snapshot(dm);
        assertThat(body(send(dm, key), 200)).isEqualTo(message);
        assertThat(snapshot(dm)).isEqualTo(before);
        for (var caller : List.of(a, b)) {
            var view = body(caller.get(ChatRequests.path(org) + dm), 200);
            assertThat(view.get("lastReadSeq").asLong()).isEqualTo(caller == a ? 1 : 0);
            assertThat(body(caller.direct(org, caller == a ? b.user : a.user), 200))
                    .isEqualTo(view);
        }
        body(send(open(admin), key), 201);
        body(b.send(org, dm, Map.of("clientMessageId", key, "text", "reply")), 201);
    }

    @Test
    void retryReturnsCurrentVersionAndDoesNotAdvanceTime() {
        body(send(dm, key), 201);
        owner.sql("update chat.message set body='Edited',version=2,edited_at=now() where conversation_id=?")
                .param(dm)
                .update();
        var before = snapshot(dm);
        var retry = body(send(dm, key), 200);
        assertThat(retry.get("text").asString()).isEqualTo("Edited");
        assertThat(retry.get("version").asInt()).isEqualTo(2);
        assertThat(snapshot(dm)).isEqualTo(before);
    }

    @Test
    void clockMovingBackDoesNotReorderMessages() {
        var future = owner.sql(
                        "update chat.conversation set created_at=now()+interval '1 day' where id=? returning created_at")
                .param(dm)
                .query(Instant.class)
                .single();
        for (int i = 0; i < 2; i++) {
            var message = body(send(dm, UUID.randomUUID()), 201);
            assertThat(Instant.parse(message.get("createdAt").asString())).isEqualTo(future);
        }
    }

    @Test
    void validateEvenOnRetry() {
        String emoji = "🚀".repeat(10000);
        body(a.send(org, dm, Map.of("clientMessageId", key, "text", emoji)), 201);
        var before = snapshot(dm);
        invalid(Map.of("clientMessageId", key, "text", emoji + "x"), "text", "SIZE");
        invalid(Map.of("clientMessageId", key), "text", "NOT_BLANK");
        for (String blank : List.of("", " \t\r\n\u0001", "\u2003"))
            invalid(Map.of("clientMessageId", key, "text", blank), "text", "NOT_BLANK");
        invalid(Map.of("text", "Private message"), "clientMessageId", "NOT_NULL");
        invalid(Map.of("clientMessageId", "oops", "text", "Private message"), "clientMessageId", "INVALID_FORMAT");
        String escaped = "{\"clientMessageId\":\"" + key + "\",\"text\":\"" + "\\ud83d\\ude80".repeat(10000) + "\"}";
        body(a.send(org, dm, escaped), 413);
        assertThat(snapshot(dm)).isEqualTo(before);
        for (String valid : List.of("\u00a0", "\u200b"))
            body(a.send(org, dm, Map.of("clientMessageId", UUID.randomUUID(), "text", valid)), 201);
    }

    void invalid(Object data, String field, String reason) {
        var reply = a.send(org, dm, data);
        var error = problem(reply, 400, "VALIDATION_FAILED").at("/errors/0");
        assertThat(reply.getBody()).doesNotContain("🚀", "oops");
        assertThat(error.path("field").asString()).isEqualTo(field);
        assertThat(error.path("reason").asString()).isEqualTo(reason);
    }

    @Test
    void hiddenFromNonParticipants() {
        var before = snapshot(dm);
        var data = Map.of("clientMessageId", key, "text", "Private message");
        for (var role : List.of(OWNER, MEMBER)) {
            rows.put(org, admin.user, role, ACTIVE);
            assertThat(problem(admin.send(org, dm, data), 404, "CONVERSATION_NOT_FOUND"))
                    .isEqualTo(problem(admin.send(org, UUID.randomUUID(), data), 404, "CONVERSATION_NOT_FOUND"));
        }
        rows.put(b.workspace, a.user, OWNER, ACTIVE);
        problem(a.send(b.workspace, dm, data), 404, "CONVERSATION_NOT_FOUND");
        assertThat(snapshot(dm)).isEqualTo(before);
    }
}
