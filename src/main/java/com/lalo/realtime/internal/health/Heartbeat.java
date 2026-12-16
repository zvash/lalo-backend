package com.lalo.realtime.internal.health;

import com.lalo.realtime.internal.socket.SessionRegistry;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
class Heartbeat {
    private final SessionRegistry sessions;

    Heartbeat(SessionRegistry sessions) {
        this.sessions = sessions;
    }

    @Scheduled(fixedDelayString = "${lalo.realtime.ping-interval}")
    void ping() {
        sessions.ping();
    }

    @Scheduled(fixedRateString = "${lalo.realtime.slot-refresh-interval}")
    void renew() {
        sessions.renewSlots();
    }
}
