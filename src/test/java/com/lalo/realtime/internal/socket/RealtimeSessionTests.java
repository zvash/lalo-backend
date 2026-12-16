package com.lalo.realtime.internal.socket;

import static org.mockito.Mockito.*;

import com.lalo.shared.UserId;
import java.util.UUID;
import java.util.concurrent.*;
import org.junit.jupiter.api.Test;
import org.springframework.web.socket.*;

class RealtimeSessionTests {
    @Test
    void blockedWriteHasIndependentDeadline() throws Exception {
        slow(false);
    }

    @Test
    void backlogIncludesInFlightBytes() throws Exception {
        slow(true);
    }

    @Test
    void oldGenerationCannotWriteAfterRejoin() throws Exception {
        var socket = mock(WebSocketSession.class);
        when(socket.isOpen()).thenReturn(true);
        var session = new RealtimeSession(
                socket,
                new UserId(UUID.randomUUID()),
                System.nanoTime() + TimeUnit.MINUTES.toNanos(1),
                mock(SessionRegistry.class));
        var release = new CountDownLatch(1);
        var writing = new CountDownLatch(1);
        var generation = new java.util.concurrent.atomic.AtomicInteger(1);
        var first = new TextMessage("ready");
        var stale = new TextMessage("stale");
        var fresh = new TextMessage("fresh");
        doAnswer(call -> {
                    writing.countDown();
                    release.await();
                    return null;
                })
                .when(socket)
                .sendMessage(first);
        session.send(first, null);
        session.start();
        try {
            org.assertj.core.api.Assertions.assertThat(writing.await(2, TimeUnit.SECONDS))
                    .isTrue();
            session.enqueue(stale, null, () -> generation.get() == 1, null);
            generation.incrementAndGet();
            session.enqueue(fresh, null, () -> generation.get() == 2, null);
            release.countDown();
            verify(socket, timeout(2000)).sendMessage(fresh);
            verify(socket, never()).sendMessage(stale);
        } finally {
            release.countDown();
            session.markClosed();
        }
    }

    private void slow(boolean overflow) throws Exception {
        var socket = mock(WebSocketSession.class);
        var registry = mock(SessionRegistry.class);
        var session = new RealtimeSession(
                socket, new UserId(UUID.randomUUID()), System.nanoTime() + TimeUnit.MINUTES.toNanos(1), registry);
        var writing = new CompletableFuture<Void>();
        var release = new CountDownLatch(1);
        when(socket.isOpen()).thenReturn(true);
        doAnswer(call -> {
                    writing.complete(null);
                    release.await();
                    return null;
                })
                .when(socket)
                .sendMessage(any());
        session.send(new TextMessage(new byte[512 * 1024]), null);
        session.start();
        try {
            writing.get(2, TimeUnit.SECONDS);
            if (overflow) session.send(new TextMessage("x"), null);
            verify(registry, timeout(overflow ? 1000 : 6500)).close(session, CloseCodes.SLOW);
        } finally {
            session.markClosed();
            release.countDown();
        }
    }
}
