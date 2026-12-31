package comms.search;

import static comms.identity.spi.MembershipStatus.*;
import static comms.identity.spi.OrganizationRole.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import comms.chat.events.MessagePosted;
import comms.organizations.events.*;
import comms.shared.*;
import comms.shared.ConversationId;
import fixture.search.SearchEngine;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import tools.jackson.databind.JsonNode;

class MemberIndexingIT extends SearchFixture {
    private JsonNode document(WorkspaceId organization, UserId user) {
        return engine.document(MEMBERS, organization, SearchEngine.member(organization, user));
    }

    private void names(String username, String nickname) {
        body(
                b.client
                        .patch()
                        .uri("/v1/workspaces/" + org.value() + "/members/me")
                        .headers(headers -> headers.setBearerAuth(b.token))
                        .contentType(MediaType.APPLICATION_JSON)
                        .body(Map.of("username", username, "nickname", nickname))
                        .retrieve()
                        .toEntity(String.class),
                200);
    }

    @Test
    @DisplayName("SRC-10, ORG-19: a member document holds membership names, email and role, never profile names")
    void documentContent() {
        names("mehmet.k", "محمد");
        await().atMost(VISIBLE).until(() -> "mehmet.k"
                .equals(document(org, b.user).at("/_source/username").asString("")));
        var source = document(org, b.user).get("_source");
        assertThat(source.propertyNames())
                .containsExactlyInAnyOrder(
                        "workspace_id", "user_id", "role", "username", "nickname", "email", "joined_at");
        assertThat(source.get("nickname").asString()).isEqualTo("محمد");
        assertThat(source.toString()).doesNotContain("Fixture User", "Canary Name", "Local User");

        names("mehmet.k", ""); // an empty nickname removes it
        await().atMost(VISIBLE)
                .until(() -> !document(org, b.user).get("_source").has("nickname"));
    }

    @Test
    void roleAndExit() {
        probe.publish(new MemberJoined(org, b.user, MemberRole.MEMBER));
        awaitIndexed();
        assertThat(document(org, b.user).at("/_source/role").asString()).isEqualTo("MEMBER");
        rows.put(org, b.user, ADMIN, ACTIVE);
        probe.publish(new MemberRoleChanged(org, b.user, MemberRole.MEMBER, MemberRole.ADMIN));
        awaitIndexed();
        assertThat(document(org, b.user).at("/_source/role").asString()).isEqualTo("ADMIN");

        rows.put(org, b.user, ADMIN, REMOVED);
        var removed = new MemberRemoved(org, b.user, RemovalReason.REMOVED);
        probe.publish(removed);
        awaitIndexed();
        assertThat(document(org, b.user).get("found").asBoolean()).isFalse();

        // A rejoin overtakes the removal.
        rows.put(org, b.user, MEMBER, ACTIVE);
        probe.publish(new MemberJoined(org, b.user, MemberRole.MEMBER));
        probe.publish(removed);
        awaitIndexed();
        assertThat(document(org, b.user).at("/_source/role").asString()).isEqualTo("MEMBER");
    }

    @Test
    @DisplayName("SRC-10: a new email reaches every organization of the person")
    void email() {
        var second = new WorkspaceId(UUID.randomUUID());
        rows.put(second, b.user, MEMBER, ACTIVE);
        var email = "new-" + UUID.randomUUID() + "@fixture.test";
        owner.sql("update org.user_profile set email=? where user_id=?")
                .params(email, b.user.value())
                .update();
        probe.publish(new UserProfileChanged(b.user, email, 1));
        awaitIndexed();
        for (var organization : List.of(org, second))
            assertThat(document(organization, b.user).at("/_source/email").asString())
                    .isEqualTo(email);
    }

    @Test
    @DisplayName("TRD 11.4: concurrent deliveries end with the current names")
    void concurrentDeliveries() throws Exception {
        try (var threads = Executors.newFixedThreadPool(4)) {
            for (int i = 0; i < 40; i++) {
                var username = "user-" + i;
                threads.submit(() -> {
                    owner.sql("update org.membership set username=? where org_id=? and user_id=?")
                            .params(username, org.value(), b.user.value())
                            .update();
                    probe.publish(new MemberNamesChanged(org, b.user));
                });
            }
        }
        awaitIndexed();
        assertThat(document(org, b.user).at("/_source/username").asString())
                .isEqualTo(directory.findActive(org, b.user).orElseThrow().username());
    }

    @Test
    @DisplayName("TRD 6.5: OrganizationDeleted removes the documents of that organization only")
    void purge() {
        var message = send("Purged");
        awaitFound(message);
        probe.publish(new MemberJoined(org, a.user, MemberRole.OWNER));
        var other = new WorkspaceId(UUID.randomUUID());
        rows.put(other, a.user, OWNER, ACTIVE);
        probe.publish(new MemberJoined(other, a.user, MemberRole.OWNER));
        awaitIndexed();
        engine.refresh(MEMBERS);

        probe.publish(new OrganizationDeleted(org));
        probe.publish(new OrganizationDeleted(org));
        awaitIndexed();
        engine.refresh(MEMBERS);
        engine.refresh(MESSAGES);
        assertThat(engine.all(MEMBERS, org)).isEmpty();
        assertThat(engine.all(MESSAGES, org)).isEmpty();
        assertThat(engine.all(MEMBERS, other)).hasSize(1);

        // A delayed Chat signal can still find the source row before Chat finishes purging.
        owner.sql("update org.organization set status='DELETING',deleted_at=now() where id=?")
                .param(org.value())
                .update();
        probe.publish(new MessagePosted(
                message, new ConversationId(dm), org, 1, 1, a.user, List.of(a.user, b.user), "control", Instant.now()));
        awaitIndexed();
        assertThat(engine.document(MESSAGES, org, message.toString())
                        .get("found")
                        .asBoolean())
                .isFalse();
    }
}
