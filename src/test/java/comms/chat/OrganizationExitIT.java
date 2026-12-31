package comms.chat;

import static fixture.chat.ChatRequests.path;
import static org.assertj.core.api.Assertions.*;
import static org.awaitility.Awaitility.await;

import comms.organizations.events.MemberRole;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

class OrganizationExitIT extends GroupFixture {
    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void exitThroughHttp(boolean remove) {
        var id = createGroup(a, b);
        post(id);
        var before = snapshot(dm);
        var base = "/v1/workspaces/" + org.value();
        done(
                remove
                        ? admin.client
                                .delete()
                                .uri(base + "/members/" + a.user.value())
                                .headers(h -> h.setBearerAuth(admin.token))
                                .retrieve()
                                .toEntity(String.class)
                        : a.client
                                .post()
                                .uri(base + "/leave")
                                .headers(h -> h.setBearerAuth(a.token))
                                .retrieve()
                                .toEntity(String.class));
        await().until(() -> events.departures(id).size() == 1);
        assertThat(snapshot(dm)).isEqualTo(before);
        var view = detail(b, id);
        assertThat(view.path("memberCount").asInt()).isOne();
        assertThat(view.path("creatorId").asString()).isEqualTo(b.user.value().toString());
        assertThat(history(b, id).at("/2/system/type").asString()).isEqualTo("memberLeftWorkspace");
        assertThat(body(b.get(path(org) + id + "/members"), 200).path("items").size())
                .isOne();
        assertThat(body(b.get(path(org) + id + "/messages"), 200).path("people").toString())
                .contains("REMOVED");
        for (var suffix : java.util.List.of("", "/members", "/messages"))
            problem(a.get(path(org) + id + suffix), 403, "NOT_A_MEMBER");
        tx.executeWithoutResult(s ->
                memberships.join(fixture.organizations.MembershipRows.organization(org), a.user, MemberRole.MEMBER));
        problem(a.get(path(org) + id), 404, "CONVERSATION_NOT_FOUND");
    }
}
