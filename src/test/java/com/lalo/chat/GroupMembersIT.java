package com.lalo.chat;

import static com.lalo.identity.spi.MembershipStatus.*;
import static com.lalo.identity.spi.OrganizationRole.*;
import static fixture.chat.ChatRequests.path;
import static org.assertj.core.api.Assertions.*;

import com.lalo.chat.events.*;
import com.lalo.shared.*;
import java.util.*;
import org.junit.jupiter.api.*;
import org.springframework.http.*;
import org.springframework.test.context.TestPropertySource;

@TestPropertySource(properties = "lalo.chat.groups.max-members=120")
class GroupMembersIT extends GroupFixture {
    @Test
    void paging() {
        var ids = new ArrayList<UUID>();
        ids.add(b.user.value());
        while (ids.size() < 119) {
            var id = UUID.randomUUID();
            rows.put(org, new UserId(id), MEMBER, ACTIVE);
            ids.add(id);
        }
        var group = created(create(a, "Team", ids, key)).get("id").asString();
        var url = path(org) + group + "/members";
        var first = body(b.get(url), 200);
        var cursor = first.get("nextCursor").asString();
        var next = body(b.get(url + "?cursor=" + cursor + "&limit=100"), 200);
        assertThat(next.get("nextCursor").isNull()).isTrue();
        var seen = new ArrayList<String>();
        for (var page : List.of(first, next))
            for (var row : page.get("items")) {
                seen.add(row.get("userId").asString());
                assertThat(row.has("lastReadSeq")).isFalse();
                assertThat(row.get("displayName").isString()).isTrue();
                assertThat(row.get("role").asString())
                        .isEqualTo(
                                row.get("userId")
                                                .asString()
                                                .equals(a.user.value().toString())
                                        ? "CREATOR"
                                        : "MEMBER");
            }
        assertThat(seen).hasSize(120).isSorted().doesNotHaveDuplicates();
        problem(admin.get(url), 404, "CONVERSATION_NOT_FOUND");
        problem(a.get(path(org) + dm + "/members"), 409, "NOT_A_GROUP");
        var smaller = path(org) + createGroup(a, b) + "/members";
        problem(a.get(smaller + "?cursor=" + cursor), 400, "VALIDATION_FAILED");
        rows.put(org, b.user, MEMBER, LEFT);
        var page = body(a.get(smaller), 200);
        var pending = page.get("items")
                .valueStream()
                .filter(n -> n.get("userId").asString().equals(b.user.value().toString()))
                .findFirst()
                .orElseThrow();
        assertThat(pending.get("status").asString()).isEqualTo("REMOVED");
        assertThat(pending.get("displayName").isNull()).isTrue();
        assertThat(page.get("items").size()).isEqualTo(2);
    }
}
