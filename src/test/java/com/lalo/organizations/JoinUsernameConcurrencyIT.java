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
@org.junit.jupiter.api.DisplayName("ORG-17 invitation names")
class JoinUsernameConcurrencyIT extends JoinNameFixture {

    @Test
    void concurrent() throws Exception {
        try (var pool = java.util.concurrent.Executors.newVirtualThreadPerTaskExecutor()) {
            var results = new ArrayList<java.util.concurrent.Future<String>>();
            var guests = java.util.stream.IntStream.range(0, 5)
                    .mapToObj(i -> new OrgRequests(port))
                    .toList();
            for (var g : guests) display(g, "Ana Lopez");
            var paths = guests.stream().map(this::path).toList();
            try (var lock = new OrgLock(db, r.org)) {
                for (int i = 0; i < 5; i++) {
                    var guest = guests.get(i);
                    var path = paths.get(i);
                    results.add(pool.submit(() -> {
                        expect(guest.send("POST", path, null, null), 200);
                        return name(guest);
                    }));
                }
                org.awaitility.Awaitility.await().until(() -> LockWaits.count(db) >= 5);
            }
            var names = new HashSet<String>();
            for (var result : results) names.add(result.get());
            assertThat(names)
                    .containsExactlyInAnyOrder("ana.lopez", "ana.lopez-2", "ana.lopez-3", "ana.lopez-4", "ana.lopez-5");
        }
    }
}
