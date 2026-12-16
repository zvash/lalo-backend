package com.lalo.realtime.internal.socket;

import com.lalo.shared.UserId;
import java.io.IOException;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.ConcurrentWebSocketSessionDecorator;

final class RealtimeSession {
    final String id = UUID.randomUUID().toString();
    final UserId user;
    private final WebSocketSession socket;
    private final AtomicBoolean closed = new AtomicBoolean();
    private volatile long deadline;

    RealtimeSession(WebSocketSession socket, UserId user, long deadline) {
        this.socket = new ConcurrentWebSocketSessionDecorator(socket, 5000, 512 * 1024);
        this.user = user;
        this.deadline = deadline;
    }

    boolean live() {
        return !closed.get() && socket.isOpen() && System.nanoTime() - deadline < 0;
    }

    boolean renew(long until) {
        if (!live()) return false;
        deadline = until;
        return live();
    }

    void writeReady(TextMessage frame, SessionRegistry registry) {
        if (!live()) {
            registry.close(this, CloseCodes.RETRY);
            return;
        }
        try {
            socket.sendMessage(frame);
        } catch (IOException | RuntimeException ignored) {
            registry.close(this, CloseCodes.ERROR);
        }
    }

    boolean markClosed() {
        return closed.compareAndSet(false, true);
    }

    void disconnect(CloseStatus status) {
        try {
            if (socket.isOpen()) socket.close(status);
        } catch (IOException | RuntimeException ignored) {
            // The peer may already be gone.
        }
    }
}
