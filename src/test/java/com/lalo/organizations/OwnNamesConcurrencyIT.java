package com.lalo.organizations;

import static com.lalo.identity.spi.MembershipStatus.*;
import static com.lalo.identity.spi.OrganizationRole.*;
import static fixture.organizations.OrgRequests.*;
import static org.assertj.core.api.Assertions.*;

import com.lalo.identity.*;
import com.lalo.identity.spi.*;
import com.lalo.shared.*;
import fixture.db.*;
import fixture.identity.*;
import fixture.organizations.*;
import java.util.*;
import org.junit.jupiter.api.Test;

@AccessWebTest
@org.springframework.context.annotation.Import(InvitationRows.class)
@org.junit.jupiter.api.DisplayName("ORG-17 ORG-18 own names")
class OwnNamesConcurrencyIT extends JoinNameFixture {
    @Test
    void race() throws Exception {
        var other = new OrgRequests(port);
        rows.put(r.org, other.user, MEMBER, ACTIVE);
        try (var pool = java.util.concurrent.Executors.newVirtualThreadPerTaskExecutor()) {
            var futures = new ArrayList<java.util.concurrent.Future<Integer>>();
            try (var lock = new OrgLock(db, r.org)) {
                for (var who : List.of(r, other))
                    futures.add(pool.submit(() -> who.patch(r.path + "/members/me", Map.of("username", "equal"))
                            .getStatusCode()
                            .value()));
                org.awaitility.Awaitility.await().until(() -> LockWaits.count(db) >= 2);
            }
            assertThat(List.of(futures.getFirst().get(), futures.getLast().get()))
                    .containsExactlyInAnyOrder(200, 409);
            var guest = new OrgRequests(port);
            display(guest, "Ana Lopez");
            var joining = pool.submit(() -> join(guest));
            expect(r.patch(r.path + "/members/me", Map.of("username", "ana.lopez-2")), 200);
            expect(joining.get(), 200);
            assertThat(name(guest)).isEqualTo("ana.lopez");
        }
    }
}
