package com.lalo;

import static org.assertj.core.api.Assertions.assertThat;

import fixture.realtime.RealtimeClient;
import fixture.web.ProbeWebTest;
import java.util.UUID;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.web.server.LocalServerPort;

@ProbeWebTest
@Tag("isolation")
class RealtimeIsolationIT {
    @Test
    void ticketAloneSelectsTheAccountAndOrganizations(@LocalServerPort int port) {
        String owner = "test-" + UUID.randomUUID();
        String other = "test-" + UUID.randomUUID();
        String org = RealtimeClient.organization(port, owner);
        RealtimeClient.organization(port, other);
        try (var socket = new RealtimeClient(
                port,
                RealtimeClient.ticket(port, owner),
                "Authorization",
                "Bearer " + other,
                "Cookie",
                "session=" + other)) {
            var ids = socket.ready();
            assertThat(ids.size()).isOne();
            assertThat(ids.get(0).asString()).isEqualTo(org);
        }
    }
}
