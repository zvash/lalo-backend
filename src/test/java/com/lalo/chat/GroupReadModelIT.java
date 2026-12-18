package com.lalo.chat;

import static fixture.chat.ChatRequests.path;
import static org.assertj.core.api.Assertions.*;

import com.lalo.chat.events.SystemEventType;
import com.lalo.chat.internal.group.SystemEvent;
import com.lalo.chat.internal.group.SystemEvents;
import com.lalo.shared.ConversationId;
import com.lalo.shared.UserId;
import fixture.chat.ChatRows;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class GroupReadModelIT extends SendFixture {
    @Test
    void historyAndPreview() {
        var id = group();
        var url = path(org) + id;
        assertThat(body(a.get(url + "/messages"), 200).get("people").size()).isZero();
        var fixture = new ChatRows(db);
        var other = new UserId(UUID.randomUUID());
        body(send(id, key), 201);
        int seq = 1;
        for (var type : SystemEventType.values()) {
            var event = new SystemEvent(
                    type,
                    type == SystemEventType.CREATOR_CHANGED || type == SystemEventType.MEMBER_LEFT_ORGANIZATION
                            ? null
                            : b.user,
                    type == SystemEventType.GROUP_RENAMED ? List.of() : List.of(other),
                    type == SystemEventType.GROUP_RENAMED ? "new" : null);
            fixture.systemMessage(org, new ConversationId(id), ++seq, SystemEvents.write(event));
        }
        var page = body(a.get(url + "/messages?afterSeq=0"), 200);
        assertThat(page.get("people").size()).isEqualTo(3);
        assertThat(page.at("/people/2/status").asString()).isEqualTo("REMOVED");
        assertThat(page.at("/people/2/displayName").isNull()).isTrue();
        int i = 1;
        for (var name : List.of(
                "groupCreated",
                "membersAdded",
                "memberRemoved",
                "memberLeft",
                "memberLeftOrganization",
                "creatorChanged",
                "groupRenamed")) {
            var item = page.get("items").get(i++);
            assertThat(item.at("/system/type").asString()).isEqualTo(name);
            for (var k : List.of("text", "senderId", "clientMessageId"))
                assertThat(item.get(k).isNull()).isTrue();
            assertThat(item.has("lastReadSeq")).isFalse();
        }
        for (var view : List.of(
                body(a.get(url), 200),
                body(a.read(org, id, Map.of("lastReadSeq", 2)), 200),
                body(a.get(path(org).replaceAll("/$", "") + "?kind=GROUP"), 200).at("/items/0"))) {
            assertThat(view.get("name").asString()).isEqualTo("Test");
            assertThat(view.get("creatorId").asString())
                    .isEqualTo(b.user.value().toString());
            assertThat(view.get("memberCount").asInt()).isEqualTo(2);
            assertThat(view.at("/lastMessage/system/name").asString()).isEqualTo("new");
            assertThat(view.at("/lastMessage/textTruncated").asBoolean()).isFalse();
        }
        var direct = body(a.get(path(org) + dm), 200);
        assertThat(direct.get("creatorId").isNull() && direct.get("name").isNull())
                .isTrue();
        assertThat(direct.get("memberCount").asInt()).isEqualTo(2);
    }
}
