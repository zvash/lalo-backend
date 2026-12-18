package com.lalo.chat;

import static com.lalo.identity.spi.MembershipStatus.*;
import static com.lalo.identity.spi.OrganizationRole.*;
import static fixture.chat.ChatRequests.path;
import static org.assertj.core.api.Assertions.*;

import com.lalo.chat.events.GroupRemovalReason;
import com.lalo.chat.events.SystemMessage;
import com.lalo.shared.ConversationId;
import com.lalo.shared.UserId;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

class GroupRemoveLeaveIT extends GroupFixture {
    @Autowired
    ConversationAccess access;

    @Test
    void removalAndReentry() {
        var id = createGroup(a, b, admin);
        var message = body(admin.send(org, id, Map.of("clientMessageId", key, "text", "Keep")), 201)
                .get("id")
                .asString();
        var before = snapshot(id);
        problem(remove(admin, id, b.user.value()), 403, "NOT_GROUP_CREATOR");
        problem(remove(a, id, a.user.value()), 409, "CANNOT_REMOVE_SELF");
        problem(remove(a, id, "bad"), 400, "VALIDATION_FAILED");
        problem(remove(a, id, UUID.randomUUID()), 404, "NOT_A_GROUP_MEMBER");
        assertThat(snapshot(id)).isEqualTo(before);
        done(remove(a, id, admin.user.value()));
        assertThat(events.departures(id).getFirst().reason()).isEqualTo(GroupRemovalReason.REMOVED_BY_CREATOR);
        assertThat(detail(a, id).get("lastReadSeq").asInt()).isEqualTo(3);
        assertThat(history(b, id).at("/1/text").asString()).isEqualTo("Keep");
        assertThat(access.isParticipant(org, admin.user, new ConversationId(id)))
                .isFalse();
        for (var reply : List.of(
                admin.get(path(org) + id),
                admin.get(path(org) + id + "/messages"),
                admin.get(path(org) + id + "/members"),
                admin.send(org, id, Map.of("clientMessageId", key, "text", "Keep")),
                admin.read(org, id, Map.of("lastReadSeq", 1)),
                admin.edit(org, id, message, Map.of("text", "Changed")),
                admin.deleteMessage(org, id, message))) problem(reply, 404, "CONVERSATION_NOT_FOUND");
        problem(remove(a, id, admin.user.value()), 404, "NOT_A_GROUP_MEMBER");
        problem(add(b, id, key, List.of(admin.user.value())), 403, "REMOVED_BY_CREATOR");
        done(leave(a, id));
        assertThat(detail(b, id).get("creatorId").asString())
                .isEqualTo(b.user.value().toString());
        addPeople(b, id, admin);
        assertThat(detail(admin, id).get("unreadCount").asInt()).isOne();
        assertThat(events.reads(id)).isEmpty();
    }

    @Test
    void handoverAndClosure() {
        var id = createGroup(a, b);
        addPeople(a, id, admin);
        done(leave(a, id));
        var event = events.departures(id).getFirst();
        assertThat(event.newCreatorId()).isEqualTo(b.user);
        assertThat(event.systemMessages()).extracting(SystemMessage::seq).containsExactly(3L, 4L);
        assertThat(event.systemMessages().getLast().createdAt())
                .isAfterOrEqualTo(event.systemMessages().getFirst().createdAt());
        assertThat(detail(b, id).get("unreadCount").asInt()).isEqualTo(4);
        assertThat(detail(admin, id).get("unreadCount").asInt()).isEqualTo(3);
        done(leave(admin, id));
        problem(leave(admin, id), 404, "CONVERSATION_NOT_FOUND");
        done(leave(b, id));
        problem(leave(b, id), 404, "CONVERSATION_NOT_FOUND");
        assertThat(owner.sql(
                                "select count(*) from chat.conversation where id=? and member_count=0 and status='CLOSED' and closed_at=last_message_at and last_seq=6 and created_by=?")
                        .params(id, a.user.value())
                        .query(Integer.class)
                        .single())
                .isOne();
        assertThat(events.departures(id).getLast().memberIds()).isEmpty();
        problem(remove(a, dm, b.user.value()), 409, "NOT_A_GROUP");
        problem(leave(a, dm), 409, "NOT_A_GROUP");
    }

    @Test
    void postgresTieAndPendingExits() {
        var low = new UserId(UUID.fromString("10000000-0000-4000-8000-000000000002"));
        var high = new UserId(UUID.fromString("8f000000-0000-4000-8000-000000000001"));
        for (int exits = 0; exits <= 2; exits++) {
            for (var user : List.of(low, high)) rows.put(org, user, MEMBER, ACTIVE);
            var id = UUID.fromString(created(create(a, "Test", List.of(high.value(), low.value()), UUID.randomUUID()))
                    .get("id")
                    .asString());
            if (exits > 0) rows.put(org, low, MEMBER, LEFT);
            if (exits == 2) rows.put(org, high, MEMBER, LEFT);
            done(leave(a, id));
            var event = events.departures(id).getFirst();
            assertThat(event.newCreatorId()).isEqualTo(exits == 1 ? high : low);
            assertThat(event.memberIds()).hasSize(2 - exits);
        }
    }
}
