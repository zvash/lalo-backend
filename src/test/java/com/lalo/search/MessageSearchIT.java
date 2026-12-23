package com.lalo.search;

import static com.lalo.identity.spi.MembershipStatus.*;
import static com.lalo.identity.spi.OrganizationRole.*;
import static org.assertj.core.api.Assertions.*;
import static org.awaitility.Awaitility.await;

import com.lalo.organizations.events.*;
import fixture.chat.ChatRequests;
import fixture.identity.*;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

class MessageSearchIT extends SearchFixture {
    String path() {
        return "/v1/orgs/" + org.value() + "/search/messages?";
    }

    JsonNode page(String query) {
        var response = a.get(path() + query);
        assertThat(response.getStatusCode().value()).isEqualTo(200);
        return JSON.readTree(response.getBody());
    }

    @Test
    @DisplayName("SRC-02 SRC-03 SRC-04 SRC-09 SRC-10 DM search, filters and history")
    void filters() {
        var id = send("release plan كتاب");
        probe.publish(new MemberJoined(org, a.user, MemberRole.OWNER));
        awaitIndexed();
        engine.refresh(MEMBERS);
        engine.refresh(MESSAGES);
        var username = directory.findActive(org, a.user).orElseThrow().username();
        var hit = page("q=\"release plan\" from:@" + username + " after:2000-01-01&with=" + b.user.value() + "&from="
                        + a.user.value() + "&conversationId=" + dm + "&before=2099-01-01T00:00:00Z")
                .at("/items/0");
        assertThat(hit.path("conversationId").asString("")).isEqualTo(dm.toString());
        assertThat(hit.path("messageId").asString("")).isEqualTo(id.toString());
        assertThat(hit.path("snippet").values()).anyMatch(p -> p.path("match").asBoolean());
        var history = a.get(ChatRequests.path(org) + dm + "/messages?afterSeq="
                + (hit.path("seq").asLong() - 1));
        assertThat(JSON.readTree(history.getBody()).at("/items/0/id").asString())
                .isEqualTo(id.toString());
        for (var query : List.of("q=کتاب", "q=plans", "with=" + b.user.value(), "from=" + a.user.value()))
            assertThat(page(query).path("items").size()).isOne();
        for (var query : List.of(
                "q=from:@unknown",
                "q=after:2001-01-01&after=2099-01-01T00:00:00Z",
                "from=" + b.user.value(),
                "conversationId=" + UUID.randomUUID(),
                "with=" + a.user.value(),
                "q=\"plan release\""))
            assertThat(page(query).path("items").size()).isZero();
    }

    @Test
    @DisplayName("SRC-06 Edits and deletions")
    void editsAndDeletes() {
        var id = send("originalword");
        awaitFound(id);
        assertThat(page("q=originalword").path("items").size()).isOne();
        assertThat(a.edit(org, dm, id, Map.of("text", "replacementword"))
                        .getStatusCode()
                        .value())
                .isEqualTo(200);
        await().atMost(VISIBLE)
                .pollInterval(Duration.ofMillis(300))
                .until(() -> page("q=replacementword").path("items").size() == 1);
        assertThat(page("q=originalword").path("items").size()).isZero();
        assertThat(a.deleteMessage(org, dm, id).getStatusCode().value()).isEqualTo(200);
        assertThat(page("q=replacementword").path("items").size()).isZero();
    }

    @Test
    @DisplayName("SRC-05 Cursor paging and binding")
    void pages() {
        for (int i = 0; i < 30; i++) {
            if (i > 0 && i % 8 == 0) {
                long until = System.nanoTime() + Duration.ofSeconds(1).toNanos();
                await().until(() -> System.nanoTime() >= until);
            }
            send("commonword");
        }
        awaitIndexed();
        engine.refresh(MESSAGES);
        for (var sort : List.of("date", "relevance")) {
            String query = "q=commonword&limit=8&sort=" + sort;
            var result = page(query);
            var cursor = result.path("nextCursor").asString();
            for (String changed : List.of(
                    "q=other&sort=" + sort, "q=commonword&sort=" + (sort.equals("date") ? "relevance" : "date")))
                assertThat(a.get(path() + changed + "&cursor=" + cursor)
                                .getStatusCode()
                                .value())
                        .isEqualTo(400);
            long seq = 30;
            while (true) {
                for (var hit : result.path("items"))
                    assertThat(hit.path("seq").asLong()).isEqualTo(seq--);
                if (result.path("nextCursor").isNull()) break;
                result = page(query + "&cursor=" + result.path("nextCursor").asString());
            }
            assertThat(seq).isZero();
        }
    }

    @Test
    void validation() {
        for (var suffix : List.of(
                "q=",
                "q=" + "x".repeat(201),
                "from=x",
                "with=x",
                "conversationId=x",
                "q=x&sort=newest",
                "after=2026-01-01",
                "before=2026-01-01T12:31:00"))
            assertThat(a.get(path() + suffix).getStatusCode().value()).isEqualTo(400);
    }
}
