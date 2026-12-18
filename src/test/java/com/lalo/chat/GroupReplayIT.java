package com.lalo.chat;

import static com.lalo.identity.spi.MembershipStatus.*;
import static com.lalo.identity.spi.OrganizationRole.*;
import static org.assertj.core.api.Assertions.*;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class GroupReplayIT extends GroupFixture {
    @Test
    void removed() {
        var id = createGroup(a, b);
        var users = List.of(admin.user.value());
        var first = body(add(b, id, key, users), 200);
        addPeople(a, id, member());
        var retry = add(b, id, key, users);
        assertThat(JSON.readTree(retry.getBody())).isEqualTo(first);
        assertThat(retry.getHeaders().getFirst("Idempotent-Replayed")).isEqualTo("true");
        assertThat(events.additions(id)).hasSize(2);
        done(remove(a, id, b.user.value()));
        var before = snapshot(id);
        assertThat(problem(add(b, id, key, users), 404, "CONVERSATION_NOT_FOUND"))
                .isEqualTo(problem(add(b, UUID.randomUUID(), UUID.randomUUID(), users), 404, "CONVERSATION_NOT_FOUND"));
        assertThat(snapshot(id)).isEqualTo(before);
        rows.put(org, b.user, MEMBER, REMOVED);
        problem(add(b, id, key, users), 403, "NOT_A_MEMBER");
    }

    @Test
    void leavingAndClosing() {
        var users = List.of(b.user.value());
        var view = created(create(a, "Team", users, key));
        var id = UUID.fromString(view.get("id").asString());
        var token = UUID.randomUUID();
        body(add(b, id, token, users), 200);
        body(rename(a, id, "Updated"), 200);
        assertThat(created(create(a, "Team", users, key))).isEqualTo(view);
        done(leave(a, id));
        problem(create(a, "Team", users, key), 404, "CONVERSATION_NOT_FOUND");
        done(leave(b, id));
        problem(add(b, id, token, users), 404, "CONVERSATION_NOT_FOUND");
        problem(create(a, "Team", users, key), 404, "CONVERSATION_NOT_FOUND");
    }
}
