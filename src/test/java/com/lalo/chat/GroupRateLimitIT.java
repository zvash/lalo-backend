package com.lalo.chat;

import static com.lalo.identity.spi.MembershipStatus.*;
import static com.lalo.identity.spi.OrganizationRole.*;
import static org.assertj.core.api.Assertions.*;

import com.lalo.chat.events.*;
import com.lalo.shared.*;
import java.util.*;
import org.junit.jupiter.api.*;
import org.springframework.http.*;

class GroupRateLimitIT extends GroupFixture {
    @Test
    void productionLimits() {
        var users = new ArrayList<UUID>();
        while (users.size() < 50) {
            var id = UUID.randomUUID();
            rows.put(org, new UserId(id), MEMBER, ACTIVE);
            users.add(id);
        }
        var group = createGroup(a, b);
        problem(
                add(a, group, UUID.randomUUID(), List.of(users.getFirst(), users.getFirst())),
                400,
                "VALIDATION_FAILED");
        body(add(a, group, key, users), 200);
        assertThat(add(a, group, key, users).getHeaders().getFirst("Idempotent-Replayed"))
                .isEqualTo("true");
        for (int i = 1; i < 4; i++)
            assertThat(body(add(a, group, UUID.randomUUID(), users), 200)
                            .get("seq")
                            .isNull())
                    .isTrue();
        var before = snapshot(group);
        var denied = add(a, group, UUID.randomUUID(), List.of(b.user.value()));
        problem(denied, 429, "RATE_LIMITED");
        assertThat(denied.getHeaders().getFirst("Retry-After")).isNotBlank();
        assertThat(snapshot(group)).isEqualTo(before);
        created(create(b, "Test", users, key));
        created(create(b, "Test", users, key));
        for (int i = 1; i < 20; i++) createGroup(b, a);
        var limited = create(b, "Test", users, UUID.randomUUID());
        problem(limited, 429, "RATE_LIMITED");
        assertThat(limited.getHeaders().getFirst("Retry-After")).isNotBlank();
    }
}
