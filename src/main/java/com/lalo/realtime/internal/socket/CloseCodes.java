package com.lalo.realtime.internal.socket;

import org.springframework.web.socket.CloseStatus;

final class CloseCodes {
    static final CloseStatus RESTART = new CloseStatus(1012, "SERVICE_RESTART");
    static final CloseStatus RETRY = new CloseStatus(1013, "TRY_AGAIN_LATER");
    static final CloseStatus REVOKED = new CloseStatus(4001, "SESSION_REVOKED");
    static final CloseStatus FULL = new CloseStatus(4003, "TOO_MANY_SESSIONS");
    static final CloseStatus ERROR = new CloseStatus(1011, "SERVER_ERROR");

    static final CloseStatus PONG = new CloseStatus(4004, "PONG_TIMEOUT");
    static final CloseStatus SLOW = new CloseStatus(4005, "SLOW_CONSUMER");

    private CloseCodes() {}

    static String reason(CloseStatus status) {
        return switch (status.getCode()) {
            case 1000, 1001 -> "normal";
            case 1003 -> "unsupported_data";
            case 1009 -> "too_large";
            case 1011 -> "server_error";
            case 1013 -> "try_again_later";
            case 4001 -> "session_revoked";
            case 4003 -> "too_many_sessions";
            case 1012 -> "shutdown";
            case 4004 -> "pong_timeout";
            case 4005 -> "slow_client";
            default -> "transport_loss";
        };
    }
}
