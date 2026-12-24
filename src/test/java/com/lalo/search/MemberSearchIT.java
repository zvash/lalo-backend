package com.lalo.search;

import static com.lalo.identity.spi.MembershipStatus.*;
import static com.lalo.identity.spi.OrganizationRole.*;
import static org.assertj.core.api.Assertions.*;

import com.lalo.organizations.events.*;
import com.lalo.shared.UserId;
import fixture.chat.ChatRequests;
import fixture.identity.*;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import tools.jackson.databind.JsonNode;

class MemberSearchIT extends SearchFixture {
    String path() {
        return "/v1/orgs/" + org.value() + "/search/members";
    }

    JsonNode find(ChatRequests caller, String query) {
        var result = caller.get(path() + "?q=" + query);
        assertThat(result.getStatusCode().value()).isEqualTo(200);
        return JSON.readTree(result.getBody());
    }

    void index() {
        var response = b.client
                .patch()
                .uri("/v1/orgs/" + org.value() + "/members/me")
                .headers(h -> h.setBearerAuth(b.token))
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("username", "maria.k", "nickname", "Maria Mohammad René کتاب"))
                .retrieve()
                .toEntity(String.class);
        assertThat(response.getStatusCode().value()).isEqualTo(200);
        awaitIndexed();
        engine.refresh(MEMBERS);
    }

    @Test
    @DisplayName("SRC-01 SRC-08 SRC-10 ORG-19 Membership names only")
    void names() {
        index();
        for (var term : List.of("mar", "k", "maria.k", "Mohamad", "Rene", "كتاب")) {
            var hit = find(a, term).at("/items/0");
            assertThat(hit.path("userId").asString("")).isEqualTo(b.user.value().toString());
            assertThat(hit.has("displayName") || hit.has("fullName")).isFalse();
        }
        assertThat(find(a, "Fixture").path("items").size()).isZero();
    }

    @Test
    @DisplayName("ORG-07 Email disclosure follows current permission")
    void email() {
        index();
        var email = directory.findActive(org, b.user).orElseThrow().email();
        var prefix = email.substring(0, 6);
        for (var role : List.of(OWNER, ADMIN, MEMBER)) {
            rows.put(org, a.user, role, ACTIVE);
            var page = find(a, prefix);
            var hit = page.at("/items/0");
            assertThat(hit.has("userId")).isTrue();
            assertThat(hit.has("email")).isEqualTo(role != MEMBER);
            assertThat(hit.path("highlights").has("email")).isEqualTo(role != MEMBER);
            if (role == MEMBER) assertThat(page.toString().contains(email)).isFalse();
        }
    }

    @Test
    void removedMemberDisappears() {
        index();
        assertThat(find(a, "mar").path("items").size()).isOne();
        rows.put(org, b.user, MEMBER, REMOVED);
        assertThat(find(a, "mar").path("items").size()).isZero();
    }

    @Test
    void validation() {
        for (var suffix : List.of("", "?q=", "?q=" + "x".repeat(101)))
            assertThat(a.get(path() + suffix).getStatusCode().value()).isEqualTo(400);
    }

    @Test
    void paging() {
        var expected = new HashSet<String>();
        for (int i = 0; i < 30; i++) {
            var user = new UserId(UUID.randomUUID());
            rows.put(org, user, MEMBER, ACTIVE);
            expected.add(user.value().toString());
            probe.publish(new MemberJoined(org, user, MemberRole.MEMBER));
        }
        awaitIndexed();
        engine.refresh(MEMBERS);
        var suffix = "fx&limit=7";
        var page = find(a, suffix);
        int count = 0;
        assertThat(a.get(path() + "?q=other&cursor=" + page.path("nextCursor").asString())
                        .getStatusCode()
                        .value())
                .isEqualTo(400);
        while (true) {
            for (var hit : page.path("items")) {
                count++;
                assertThat(expected.remove(hit.path("userId").asString())).isTrue();
            }
            if (page.path("nextCursor").isNull()) break;
            page = find(a, suffix + "&cursor=" + page.path("nextCursor").asString());
        }
        assertThat(count).isEqualTo(30);
    }
}
