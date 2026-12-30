package comms.realtime.internal.health;

import comms.realtime.internal.socket.SessionRegistry;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
class Heartbeat {
    private final SessionRegistry sessions;

    Heartbeat(SessionRegistry sessions) {
        this.sessions = sessions;
    }

    @Scheduled(fixedDelayString = "${comms.realtime.ping-interval}")
    void ping() {
        sessions.ping();
    }

    @Scheduled(fixedRateString = "${comms.realtime.slot-refresh-interval}")
    void renew() {
        sessions.renewSlots();
    }
}
