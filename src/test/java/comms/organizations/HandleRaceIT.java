package comms.organizations;

import static fixture.organizations.OrgRequests.*;
import static org.assertj.core.api.Assertions.*;

import comms.identity.spi.*;
import fixture.identity.AccessWebTest;
import fixture.organizations.*;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;

@AccessWebTest
class HandleRaceIT {
    @Test
    void oneReservation(@Autowired MembershipRows rows, @LocalServerPort int port) throws Exception {
        var users = java.util.stream.IntStream.range(0, 20)
                .mapToObj(n -> new OrgRequests(port))
                .toList();
        var first = users.getFirst();
        for (var user : users) rows.put(first.org, user.user, OrganizationRole.MEMBER, MembershipStatus.ACTIVE);
        var path = first.workspacePath + "/members/me";
        var barrier = new CyclicBarrier(20);
        try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
            var results = users.stream()
                    .map(user -> pool.submit(() -> {
                        barrier.await(10, TimeUnit.SECONDS);
                        var result = user.patch(path, Map.of("username", "Shared.Name"));
                        if (result.getStatusCode().value() == 409) {
                            error(result, 409, "HANDLE_TAKEN");
                            return false;
                        }
                        assertThat(expect(result, 200).get("username").asString())
                                .isEqualTo("shared.name");
                        return true;
                    }))
                    .toList();
            int winner = -1;
            for (int n = 0; n < results.size(); n++)
                if (results.get(n).get(30, TimeUnit.SECONDS)) {
                    assertThat(winner).isEqualTo(-1);
                    winner = n;
                }
            assertThat(winner).isNotNegative();
            expect(users.get(winner).patch(path, Map.of("username", "next.name")), 200);
            expect(users.get((winner + 1) % users.size()).patch(path, Map.of("username", "shared.name")), 200);
        }
    }
}
