package comms.chat;

import static comms.identity.spi.MembershipStatus.*;
import static comms.identity.spi.OrganizationRole.MEMBER;
import static fixture.chat.ChatRequests.path;
import static org.assertj.core.api.Assertions.*;
import static org.awaitility.Awaitility.await;

import java.util.*;
import org.junit.jupiter.api.*;
import org.springframework.jdbc.core.simple.JdbcClient;
import tools.jackson.databind.JsonNode;

@DisplayName("CHT-10: conversation summary")
class ConversationSummaryIT extends SendFixture {
    @Test
    void peerExitDuringNameLookup() throws Exception {
        var source = new org.springframework.jdbc.datasource.DriverManagerDataSource(
                db.getJdbcUrl(), "comms_owner", "local-owner");
        var jdbc = JdbcClient.create(source);
        var tx = new org.springframework.transaction.support.TransactionTemplate(
                new org.springframework.jdbc.datasource.DataSourceTransactionManager(source));
        try (var pool = java.util.concurrent.Executors.newVirtualThreadPerTaskExecutor()) {
            var pending = tx.execute(status -> {
                jdbc.sql("lock table chat.conversation in access exclusive mode")
                        .update();
                var response = pool.submit(this::detail);
                await().until(() -> owner.sql(
                                "select exists(select from pg_locks where relation='chat.conversation'::regclass and not granted)")
                        .query(Boolean.class)
                        .single());
                jdbc.sql(
                                "update org.workspace_member set status='LEFT',ended_at=now(),ended_by=user_id,display_name='Changed' where workspace_id=? and user_id=?")
                        .params(org.value(), b.user.value())
                        .update();
                return response;
            });
            var peer = pending.get().get("otherUser");
            assertThat(peer.get("status").asString()).isEqualTo("ACTIVE");
            assertThat(peer.get("nickname").isNull()).isTrue();
            assertThat(detail().at("/otherUser/status").asString()).isEqualTo("REMOVED");
        }
    }

    JsonNode detail() {
        return body(a.get(path(org) + dm), 200);
    }

    @Test
    void summary() {
        var empty = detail();
        assertThat(body(a.direct(org, b.user), 200)).isEqualTo(empty);
        assertThat(empty.get("lastMessage").isNull()).isTrue();
        assertThat(empty.get("unreadCount").asLong()).isZero();
        assertThat(empty.at("/otherUser/userId")).isEqualTo(empty.get("otherUserId"));
        assertThat(empty.at("/otherUser/status").asString()).isEqualTo("ACTIVE");
        var family = "👨‍👩‍👧‍👦";
        var text = family.repeat(300);
        for (int i = 0; i < 6; i++) body(send(dm, UUID.randomUUID()), 201);
        body(a.send(org, dm, Map.of("clientMessageId", key, "text", text)), 201);
        assertThat(detail().at("/lastMessage/text").asString()).isEqualTo(family.repeat(28));
        assertThat(detail().at("/lastMessage/textTruncated").asBoolean()).isTrue();
        assertThat(body(b.get(path(org) + dm + "/messages"), 200)
                        .at("/items/0/text")
                        .asString())
                .isEqualTo(text);
        owner.sql("update chat.conversation_member set last_read_seq=2 where conversation_id=? and user_id=?")
                .params(dm, b.user.value())
                .update();
        assertThat(detail().get("unreadCount").asLong()).isZero();
        var peer = body(b.get(path(org) + dm), 200);
        assertThat(peer.get("unreadCount").asLong()).isEqualTo(5);
        assertThat(peer.get("lastReadSeq").asLong()).isEqualTo(2);
    }

    @Test
    @DisplayName("ORG-09, CHT-12: current and former names")
    void names() {
        b.client
                .patch()
                .uri("/v1/me")
                .headers(h -> h.setBearerAuth(b.token))
                .body(Map.of("displayName", "Updated"))
                .retrieve()
                .toBodilessEntity();
        assertThat(detail().get("otherUser").toString()).doesNotContain("Updated", "displayName");
        b.client
                .patch()
                .uri("/v1/workspaces/" + org.value() + "/members/me")
                .headers(h -> h.setBearerAuth(b.token))
                .body(Map.of("nickname", "Chosen"))
                .retrieve()
                .toBodilessEntity();
        assertThat(detail().at("/otherUser/nickname").asString()).isEqualTo("Chosen");
        for (var state : List.of(LEFT, REMOVED)) {
            rows.put(org, b.user, MEMBER, state);
            var peer = detail().get("otherUser");
            assertThat(peer.get("status").asString()).isEqualTo("REMOVED");
            assertThat(peer.get("username").isNull()).isTrue();
            assertThat(peer.get("nickname").isNull()).isTrue();
            body(a.get(path(org) + dm + "/messages"), 200);
        }
    }

    @Test
    void groupPreview() {
        var g = group();
        body(send(g, key), 201);
        var view = body(a.get(path(org) + g), 200);
        assertThat(view.get("otherUser").isNull()).isTrue();
        assertThat(view.get("otherUserId").isNull()).isTrue();
        assertThat(view.at("/lastMessage/text").asString()).isEqualTo("Private message");
    }
}
