package com.lalo.chat;

import static com.lalo.identity.spi.MembershipStatus.*;
import static com.lalo.identity.spi.OrganizationRole.MEMBER;
import static fixture.chat.ChatRequests.path;
import static org.assertj.core.api.Assertions.*;

import com.lalo.shared.ConversationId;
import fixture.chat.ChatRows;
import java.util.*;
import org.junit.jupiter.api.*;
import tools.jackson.databind.JsonNode;

@DisplayName("CHT-10: conversation list")
class ConversationListIT extends SendFixture {
    String base() {
        return path(org).replaceAll("/$", "");
    }

    JsonNode page(String query) {
        return body(a.get(base() + "?" + query), 200);
    }

    List<String> ids(int size) {
        var result = new ArrayList<String>();
        String cursor = "";
        do {
            var p = page("limit=" + size + cursor);
            for (var item : p.get("items")) result.add(item.get("id").asString());
            cursor = p.get("nextCursor").isNull()
                    ? null
                    : "&cursor=" + p.get("nextCursor").asString();
        } while (cursor != null && result.size() < 200);
        return result;
    }

    @Test
    void stablePages() {
        var chat = new ChatRows(db);
        chat.bulkGroups(org, a.user, 115);
        var stamp = java.time.Instant.parse("2026-02-01T10:00:00.123456Z");
        for (int i = 0; i < 3; i++) chat.lastMessageAt(chat.direct(org, a.user, 0), stamp);
        chat.direct(org, a.user, null);
        chat.group(org, a.user, true, true);
        chat.group(org, a.user, false, true);
        var all = ids(50);
        assertThat(all).hasSize(120).doesNotHaveDuplicates().isEqualTo(ids(100));
        assertThat(all.subList(0, 3)).isSortedAccordingTo(Comparator.reverseOrder());
        assertThat(all.subList(118, 120)).isSortedAccordingTo(Comparator.reverseOrder());
        assertThat(ids(1)).isEqualTo(all);
    }

    @Test
    void liveOrderAndPrivacy() {
        var g = group();
        body(send(g, key), 201);
        var first = page("limit=1");
        assertThat(first.at("/items/0/id").asString()).isEqualTo(g.toString());
        body(send(g, UUID.randomUUID()), 201);
        for (int i = 0; i < 5; i++) body(send(dm, UUID.randomUUID()), 201);
        assertThat(page("cursor=" + first.get("nextCursor").asString())
                        .get("items")
                        .size())
                .isZero();
        new ChatRows(db).readTo(new ConversationId(dm), b.user, 2);
        assertThat(page("").at("/items/0/id").asString()).isEqualTo(dm.toString());
        assertThat(page("").at("/items/0/unreadCount").asLong()).isZero();
        assertThat(body(b.get(base()), 200).at("/items/0/unreadCount").asLong()).isEqualTo(3);
        rows.put(org, b.user, MEMBER, LEFT);
        assertThat(page("kind=DIRECT").at("/items/0/otherUser/status").asString())
                .isEqualTo("REMOVED");
        problem(b.get(base()), 403, "NOT_A_MEMBER");
    }

    @Test
    void filters() {
        assertThat(page("kind=GROUP").get("items").size()).isZero();
        group();
        assertThat(page("kind=GROUP").get("items").size()).isOne();
        assertThat(page("kind=DIRECT").get("items").size()).isOne();
        var cursor = page("limit=1").get("nextCursor").asString();
        for (var q : List.of(
                "kind=direct",
                "kind=",
                "kind= DIRECT",
                "kind=DIRECT&kind=GROUP",
                "kind=CHANNEL",
                "cursor=" + cursor + "=",
                "cursor=x",
                "cursor=" + "x".repeat(513),
                "cursor=" + cursor + "&kind=DIRECT",
                "limit=0",
                "limit=101")) {
            var error = problem(a.get(base() + "?" + q), 400, "VALIDATION_FAILED");
            assertThat(error.at("/errors/0/field").asString()).isEqualTo(q.split("=")[0]);
            if (!q.startsWith("limit"))
                assertThat(error.at("/errors/0/reason").asString()).isEqualTo("INVALID_FORMAT");
        }
    }
}
