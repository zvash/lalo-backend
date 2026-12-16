package com.lalo.realtime.internal.socket;

import com.lalo.realtime.internal.RealtimeProperties;
import com.lalo.shared.UserId;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.BinaryMessage;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import org.springframework.web.socket.handler.AbstractWebSocketHandler;

@Component
final class RealtimeWebSocketHandler extends AbstractWebSocketHandler {
    private final SessionRegistry sessions;
    private final long limit;

    RealtimeWebSocketHandler(SessionRegistry sessions, RealtimeProperties settings) {
        this.sessions = sessions;
        limit = settings.maxInboundMessage().toBytes();
    }

    @Override
    public void afterConnectionEstablished(WebSocketSession socket) {
        sessions.open(socket, (UserId) socket.getAttributes().get(TicketHandshakeInterceptor.USER));
    }

    @Override
    protected void handleTextMessage(WebSocketSession socket, TextMessage message) {
        reject(socket, message.asBytes().length);
    }

    @Override
    protected void handleBinaryMessage(WebSocketSession socket, BinaryMessage message) {
        reject(socket, message.getPayloadLength());
    }

    @Override
    protected void handlePongMessage(WebSocketSession socket, org.springframework.web.socket.PongMessage pong) {
        if (socket.getAttributes().get(RealtimeSession.class.getName()) instanceof RealtimeSession session)
            session.pong();
    }

    private void reject(WebSocketSession socket, int bytes) {
        finish(
                socket,
                bytes > limit
                        ? CloseStatus.TOO_BIG_TO_PROCESS
                        : CloseStatus.NOT_ACCEPTABLE.withReason("Unsupported data"));
    }

    @Override
    public void handleTransportError(WebSocketSession socket, Throwable error) {
        finish(socket, CloseCodes.ERROR);
    }

    @Override
    public void afterConnectionClosed(WebSocketSession socket, CloseStatus status) {
        finish(socket, status);
    }

    private void finish(WebSocketSession socket, CloseStatus status) {
        if (socket.getAttributes().get(RealtimeSession.class.getName()) instanceof RealtimeSession session) {
            sessions.close(session, status);
        }
    }
}
