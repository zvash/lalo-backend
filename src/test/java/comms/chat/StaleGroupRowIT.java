package comms.chat;

import static fixture.chat.ChatRequests.path;
import static org.assertj.core.api.Assertions.*;

import comms.organizations.events.MemberRole;
import comms.shared.ConversationId;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

@org.springframework.context.annotation.Import(ExitCleanupHold.class)
@org.springframework.test.context.bean.override.mockito.MockitoSpyBean(
        types = comms.chat.internal.group.OrganizationExits.class)
class StaleGroupRowIT extends GroupFixture {
    @org.springframework.beans.factory.annotation.Autowired
    ExitCleanupHold hold;

    @org.junit.jupiter.api.BeforeEach
    void pauseExit() {
        hold.fail();
    }

    @org.junit.jupiter.api.AfterEach
    void finishExit() {
        hold.resume();
    }

    @Test
    void rejoin(@Autowired ConversationAccess access) {
        var id = createGroup(a, b);
        var other = createGroup(a, b, admin);
        var ids = List.of(admin.user.value());
        body(add(b, id, key, ids), 200);
        exit(false, true);
        tx.executeWithoutResult(s ->
                memberships.join(fixture.organizations.MembershipRows.organization(org), b.user, MemberRole.MEMBER));
        assertThat(access.activeConversationIds(org, b.user)).containsExactly(new ConversationId(dm));
        assertThat(b.get(path(org).replaceAll("/$", "")).getBody()).doesNotContain(id.toString());
        for (var suffix : List.of("", "/members", "/messages"))
            problem(b.get(path(org) + id + suffix), 404, "CONVERSATION_NOT_FOUND");
        problem(b.send(org, id, Map.of("clientMessageId", key, "text", "Try")), 404, "CONVERSATION_NOT_FOUND");
        problem(add(b, id, key, ids), 404, "CONVERSATION_NOT_FOUND");
        body(send(id, key), 201);
        assertThat(events.posted(id).getFirst().participantIds()).doesNotContain(b.user);
        done(leave(a, other));
        assertThat(detail(admin, other).path("creatorId").asString())
                .isEqualTo(admin.user.value().toString());
        assertThat(addPeople(a, id, b).path("added").toString())
                .contains(b.user.value().toString());
        hold.resume();
        assertThat(events.departures(id)).hasSize(1);
        assertThat(detail(b, id).path("unreadCount").asInt()).isOne();
        assertThat(events.departures(other)).hasSize(2);
    }
}
