package com.lalo.realtime.internal.socket;

import static org.assertj.core.api.Assertions.assertThat;

import fixture.db.OwnerJdbc;
import fixture.identity.*;
import fixture.realtime.RealtimeClient;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.testcontainers.postgresql.PostgreSQLContainer;

@AccessWebTest
class AccountRecheckIT {
    @org.springframework.test.context.bean.override.mockito.MockitoSpyBean
    com.lalo.identity.AccountStatus accounts;

    @org.springframework.test.context.bean.override.mockito.MockitoSpyBean
    com.lalo.organizations.MemberDirectory directory;

    @Test
    void blockedMembershipReadCannotExtendAccess() throws Exception {
        var user = new AccessRequests(port);
        var release = new java.util.concurrent.CountDownLatch(1);
        var entered = new java.util.concurrent.CountDownLatch(1);
        try (var socket = new RealtimeClient(port, RealtimeClient.ticket(port, user.token))) {
            socket.ready();
            org.mockito.Mockito.doAnswer(call -> {
                        entered.countDown();
                        release.await(10, TimeUnit.SECONDS);
                        return call.callRealMethod();
                    })
                    .when(directory)
                    .activeOrganizations(org.mockito.Mockito.anyCollection());

            assertThat(entered.await(6, TimeUnit.SECONDS)).isTrue();
            assertThat(socket.closeCode()).isEqualTo(1013);
        } finally {
            release.countDown();
        }
    }

    @Test
    void transientErrorAndBlockedRetry() throws Exception {
        var user = new AccessRequests(port);
        var release = new java.util.concurrent.CountDownLatch(1);
        var entered = new java.util.concurrent.CountDownLatch(1);
        try (var socket = new RealtimeClient(port, RealtimeClient.ticket(port, user.token))) {
            socket.ready();
            org.mockito.Mockito.doThrow(new IllegalStateException())
                    .doCallRealMethod()
                    .doAnswer(call -> {
                        entered.countDown();
                        release.await(10, TimeUnit.SECONDS);
                        return call.callRealMethod();
                    })
                    .when(accounts)
                    .active(org.mockito.Mockito.anyCollection());

            org.awaitility.Awaitility.await().until(() -> {
                registry.tick(System.nanoTime(), System.nanoTime() + TimeUnit.MINUTES.toNanos(4));
                return entered.getCount() == 0;
            });
            assertThat(socket.closed).isNotDone();
            registry.tick(System.nanoTime(), System.nanoTime() + TimeUnit.MINUTES.toNanos(5));
            assertThat(socket.closeCode()).isEqualTo(1013);
        } finally {
            release.countDown();
        }
    }

    @LocalServerPort
    int port;

    @Autowired
    SessionRegistry registry;

    @Test
    void disabled(@Autowired PostgreSQLContainer db) throws Exception {
        var user = new AccessRequests(port);
        try (var socket = new RealtimeClient(port, RealtimeClient.ticket(port, user.token))) {
            socket.ready();
            new OwnerJdbc(db)
                    .client()
                    .sql("update iam.identity_link set status='DISABLED' where user_id=?")
                    .param(user.user.value())
                    .update();
            registry.tick(System.nanoTime(), System.nanoTime() + TimeUnit.MINUTES.toNanos(4));
            socket.next("session.revoked");
            assertThat(socket.closeCode()).isEqualTo(4001);
        }
    }

    @Test
    void expired() {
        var user = new AccessRequests(port);
        try (var socket = new RealtimeClient(port, RealtimeClient.ticket(port, user.token))) {
            socket.ready();
            registry.tick(System.nanoTime(), System.nanoTime() + TimeUnit.MINUTES.toNanos(5));
            assertThat(socket.closeCode()).isEqualTo(1013);
        }
    }
}
