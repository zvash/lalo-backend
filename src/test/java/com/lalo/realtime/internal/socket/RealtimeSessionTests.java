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
