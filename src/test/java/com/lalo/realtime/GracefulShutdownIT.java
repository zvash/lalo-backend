package com.lalo.realtime;

import static org.assertj.core.api.Assertions.assertThat;

import com.lalo.*;
import fixture.realtime.*;
import fixture.web.ProbeConfiguration;
import java.util.*;
import org.junit.jupiter.api.Test;

class GracefulShutdownIT {
    @Test
    void restart() throws Exception {
        try (var db = PostgresTestConfiguration.container();
                var valkey = new org.testcontainers.containers.GenericContainer<>(TestImages.VALKEY)
                        .withExposedPorts(6379)) {
            db.start();
            valkey.start();
            var args = new ArrayList<String>();
            PostgresTestConfiguration.properties(db).forEach((key, value) -> args.add("--" + key + "=" + value.get()));
            args.add("--server.port=0");
            args.add("--spring.data.redis.port=" + valkey.getMappedPort(6379));
            try (var context = new org.springframework.boot.builder.SpringApplicationBuilder(
                            LaloApplication.class, ProbeConfiguration.class)
                    .run(args.toArray(String[]::new))) {
                int port = context.getEnvironment().getRequiredProperty("local.server.port", Integer.class);
                String token = "test-" + UUID.randomUUID();
                var lifecycle = context.getBean("realtimeShutdown", org.springframework.context.SmartLifecycle.class);
                try (var initial = new RealtimeClient(port, RealtimeClient.ticket(port, token))) {
                    initial.ready();
                    lifecycle.stop();
                    initial.next("server.shutdown");
                    assertThat(initial.closeCode()).isEqualTo(1012);
                    lifecycle.start();
                }
                var sockets = new ArrayList<RealtimeClient>();
                try {
                    for (int i = 0; i < 3; i++) {
                        var socket = new RealtimeClient(port, RealtimeClient.ticket(port, token));
                        sockets.add(socket);
                        socket.ready();
                    }
                    var ticket = RealtimeClient.ticket(port, token);
                    var refusal = new java.util.concurrent.CompletableFuture<Integer>();
                    // Observe the gap between the realtime and web server shutdown phases.
                    context.getBeanFactory()
                            .registerSingleton("shutdownProbe", new org.springframework.context.SmartLifecycle() {
                                public int getPhase() {
                                    return DEFAULT_PHASE - 600;
                                }

                                public boolean isRunning() {
                                    return true;
                                }

                                public void start() {}

                                public void stop() {
                                    try {
                                        refusal.complete(RawWebSocket.upgrade(port, "?ticket=" + ticket, ""));
                                    } catch (Exception failure) {
                                        refusal.completeExceptionally(failure);
                                    }
                                }
                            });
                    long start = System.nanoTime();
                    context.close();
                    assertThat(refusal.get(2, java.util.concurrent.TimeUnit.SECONDS))
                            .isEqualTo(503);
                    assertThat(java.time.Duration.ofNanos(System.nanoTime() - start))
                            .isLessThan(java.time.Duration.ofSeconds(10));
                    for (var socket : sockets) {
                        assertThat(socket.next("server.shutdown")
                                        .at("/data/reconnectAfterMs")
                                        .asInt())
                                .isBetween(0, 5000);
                        assertThat(socket.closeCode()).isEqualTo(1012);
                    }
                } finally {
                    sockets.forEach(RealtimeClient::close);
                }
            }
        }
    }
}
