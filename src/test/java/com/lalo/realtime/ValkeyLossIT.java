package com.lalo.realtime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import com.lalo.realtime.internal.socket.SessionRegistry;
import fixture.realtime.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

class ValkeyLossIT extends OutageFixture {
    private RealtimeClient open() {
        var socket = new RealtimeClient(port, RealtimeClient.ticket(port, sender.token));
        socket.ready();
        return socket;
    }

    @Test
    void disconnectAndRecovery(@Autowired SessionRegistry registry) throws Exception {
        try (var first = open()) {
            valkey.execInContainer("valkey-cli", "CLIENT", "KILL", "TYPE", "pubsub");
            assertThat(first.closeCode()).isEqualTo(1013);
        }
        await().until(registry::accepting);
        try (var second = open()) {
            var docker = valkey.getDockerClient();
            var id = valkey.getContainerId();
            docker.stopContainerCmd(id).exec();
            try {
                assertThat(second.closeCode()).isEqualTo(1013);
                assertThat(sender.client
                                .post()
                                .uri("/v1/realtime/tickets")
                                .headers(h -> h.setBearerAuth(sender.token))
                                .retrieve()
                                .toBodilessEntity()
                                .getStatusCode()
                                .value())
                        .isEqualTo(503);
                send("offline");
            } finally {
                docker.startContainerCmd(id).exec();
            }
        }
        await().atMost(java.time.Duration.ofSeconds(25)).until(registry::accepting);
        Thread.sleep(1100);
        try (var restored = open()) {
            var id = send("online");
            assertThat(restored.next("message.created").at("/data/message/id").asString())
                    .isEqualTo(id);
        }
    }
}
