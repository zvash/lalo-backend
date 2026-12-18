package com.lalo.chat;

import static com.lalo.identity.spi.MembershipStatus.*;
import static com.lalo.identity.spi.OrganizationRole.*;
import static org.assertj.core.api.Assertions.*;

import com.lalo.chat.events.*;
import com.lalo.shared.*;
import java.util.*;
import org.junit.jupiter.api.*;
import org.springframework.http.*;
import org.springframework.test.context.TestPropertySource;

@TestPropertySource(properties = "lalo.chat.groups.max-members=4")
class GroupAddIT extends GroupFixture {
    @Test
    void fullHistoryAndUnread() throws Exception {
        var id = createGroup(a, b);
        body(send(id, key), 201);
        var other = member();
        var result = addPeople(b, id, other, b, admin, a);
        assertThat(result.get("added")).isEqualTo(JSON.valueToTree(List.of(other.user.value(), admin.user.value())));
        assertThat(result.get("alreadyMembers")).isEqualTo(JSON.valueToTree(List.of(b.user.value(), a.user.value())));
        assertThat(result.get("memberCount").asInt()).isEqualTo(4);
        assertThat(result.get("seq").asInt()).isEqualTo(3);
        assertThat(detail(admin, id).get("lastReadSeq").asInt()).isEqualTo(2);
        assertThat(detail(admin, id).get("unreadCount").asInt()).isOne();
        assertThat(history(admin, id).at("/1/text").asString()).isEqualTo("Private message");
        assertThat(detail(b, id).get("lastReadSeq").asInt()).isEqualTo(3);
        assertThat(detail(a, id).get("unreadCount").asInt()).isOne();
        var before = snapshot(id);
        assertThat(addPeople(b, id, admin).get("seq").isNull()).isTrue();
        assertThat(snapshot(id)).isEqualTo(before);
        body(send(id, UUID.randomUUID()), 201);
        assertThat(detail(admin, id).get("unreadCount").asInt()).isEqualTo(2);
        assertThat(JSON.readTree(new java.io.File("api/openapi.json"))
                        .get("paths")
                        .get("/v1/orgs/{orgId}/conversations/{id}/members")
                        .at("/post/description")
                        .asString())
                .contains("full history", "GRP-06");
    }

    @Test
    void readmission() {
        for (var reason : List.of("LEFT", "LEFT_ORGANIZATION", "REMOVED_BY_CREATOR")) {
            var id = createGroup(a, b, admin);
            var actor = reason.equals("LEFT")
                    ? admin.user.value()
                    : reason.equals("REMOVED_BY_CREATOR") ? a.user.value() : null;
            owner.sql(
                            "update chat.conversation_member set status='ENDED',ended_at=now(),ended_by=?,end_reason=? where conversation_id=? and user_id=?")
                    .params(actor, reason, id, admin.user.value())
                    .update();
            owner.sql("update chat.conversation set member_count=2 where id=?")
                    .param(id)
                    .update();
            var before = snapshot(id);
            if (reason.equals("REMOVED_BY_CREATOR")) {
                problem(
                        add(
                                b,
                                id,
                                UUID.randomUUID(),
                                List.of(admin.user.value(), member().user.value())),
                        403,
                        "REMOVED_BY_CREATOR");
                problem(
                        add(b, id, UUID.randomUUID(), List.of(admin.user.value(), UUID.randomUUID())),
                        422,
                        "NOT_ACTIVE_MEMBERS");
                assertThat(snapshot(id)).isEqualTo(before);
                addPeople(a, id, admin);
            } else addPeople(b, id, admin);
            assertThat(detail(admin, id).get("lastReadSeq").asInt()).isOne();
            assertThat(owner.sql(
                                    "select joined_seq from chat.conversation_member where conversation_id=? and user_id=? and end_reason is null and role='MEMBER'")
                            .params(id, admin.user.value())
                            .query(Long.class)
                            .single())
                    .isEqualTo(2);
        }
    }

    @Test
    void atomicRefusal() {
        var id = createGroup(a, b, admin);
        var before = snapshot(id);
        problem(add(a, id, key, List.of(member().user.value(), member().user.value())), 409, "GROUP_FULL");
        problem(add(b, id, UUID.randomUUID(), List.of(UUID.randomUUID())), 422, "NOT_ACTIVE_MEMBERS");
        problem(add(a, dm, UUID.randomUUID(), List.of(admin.user.value())), 409, "NOT_A_GROUP");
        problem(add(a, id, UUID.randomUUID(), Collections.nCopies(51, b.user.value())), 400, "VALIDATION_FAILED");
        problem(add(a, id, UUID.randomUUID(), List.of(b.user.value(), b.user.value())), 400, "VALIDATION_FAILED");
        assertThat(snapshot(id)).isEqualTo(before);
    }
}
