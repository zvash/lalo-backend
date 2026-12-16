package com.lalo.realtime.internal.socket;

import com.lalo.realtime.internal.fanout.ChannelFrame;
import com.lalo.shared.UserId;
import java.io.IOException;
import java.util.UUID;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import org.jspecify.annotations.Nullable;
import org.springframework.web.socket.*;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.adapter.NativeWebSocketSession;
import org.springframework.web.socket.handler.ConcurrentWebSocketSessionDecorator;

final class RealtimeSession {
    private static final int LIMIT = 512 * 1024;

    private record Write(
            WebSocketMessage<?> message,
            @Nullable ChannelFrame event,
            int bytes,
            java.util.function.BooleanSupplier valid,
            @Nullable CloseStatus terminal) {}

    private final LinkedBlockingQueue<Write> queue = new LinkedBlockingQueue<>();
    private final SessionRegistry registry;
    private final Thread writer = Thread.ofVirtual().unstarted(this::drain);
    private int backlog;
    private boolean stopping;
    private int missed;

    synchronized void pong() {
        missed = 0;
    }

    synchronized void ping(int limit) {
        if (stopping || closed.get()) return;
        if (missed >= limit) {
            stopping = true;
            Thread.startVirtualThread(() -> registry.close(this, CloseCodes.PONG));
            return;
        }
        missed++;
        send(new PingMessage(), null);
    }

    final String id = UUID.randomUUID().toString();
    final UserId user;
    private final WebSocketSession socket;
    private final AtomicBoolean closed = new AtomicBoolean();
    private volatile long deadline;

    RealtimeSession(WebSocketSession socket, UserId user, long deadline, SessionRegistry registry) {
        this.registry = registry;
        if (socket instanceof NativeWebSocketSession nativeSocket
                && nativeSocket.getNativeSession() instanceof jakarta.websocket.Session transport) {
            transport.getUserProperties().put("org.apache.tomcat.websocket.BLOCKING_SEND_TIMEOUT", 5000L);
        }
        this.socket = new ConcurrentWebSocketSessionDecorator(socket, 5000, LIMIT);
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

    void start() {
        writer.start();
    }

    synchronized void send(WebSocketMessage<?> message, @Nullable ChannelFrame event) {
        enqueue(message, event, () -> true, null);
    }

    synchronized void finish(WebSocketMessage<?> message, CloseStatus code) {
        if (stopping || closed.get()) return;
        queue.clear();
        backlog = 0;
        enqueue(message, null, () -> true, code);
        stopping = true;
    }

    synchronized void enqueue(
            WebSocketMessage<?> message,
            @Nullable ChannelFrame event,
            java.util.function.BooleanSupplier valid,
            @Nullable CloseStatus terminal) {
        if (closed.get() || stopping || !valid.getAsBoolean()) return;
        int bytes = message.getPayloadLength();
        if (bytes > LIMIT - backlog) {
            stopping = true;
            Thread.startVirtualThread(() -> registry.close(this, CloseCodes.SLOW));
            return;
        }
        backlog += bytes;
        queue.add(new Write(message, event, bytes, valid, terminal));
    }

    private void drain() {
        try {
            while (!closed.get()) {
                var write = queue.take();
                if (!live()) {
                    registry.close(this, CloseCodes.RETRY);
                    return;
                }
                if (!write.valid.getAsBoolean()) {
                    synchronized (this) {
                        backlog -= write.bytes();
                    }
                    continue;
                }
                var timeout = new CompletableFuture<Void>();
                timeout.orTimeout(5, TimeUnit.SECONDS).exceptionally(failure -> {
                    Thread.startVirtualThread(() -> registry.close(this, CloseCodes.SLOW));
                    return null;
                });
                try {
                    socket.sendMessage(write.message());
                } finally {
                    timeout.complete(null);
                }
                synchronized (this) {
                    backlog -= write.bytes();
                }
                if (write.terminal != null) {
                    registry.close(this, write.terminal);
                    return;
                }
                if (write.event() != null) registry.delivered(write.event());
            }
        } catch (InterruptedException stopped) {
            Thread.currentThread().interrupt();
        } catch (IOException | RuntimeException failure) {
            registry.close(this, CloseCodes.ERROR);
        }
    }

    boolean markClosed() {
        if (!closed.compareAndSet(false, true)) return false;
        if (Thread.currentThread() != writer) writer.interrupt();
        queue.clear();
        return true;
    }

    void disconnect(CloseStatus status) {
        try {
            if (socket.isOpen()) socket.close(status);
        } catch (IOException | RuntimeException ignored) {
            // The peer may already be gone.
        }
    }
}
