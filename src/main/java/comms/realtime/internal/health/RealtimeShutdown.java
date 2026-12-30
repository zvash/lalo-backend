package comms.realtime.internal.health;

import comms.realtime.internal.socket.SessionRegistry;
import org.springframework.context.SmartLifecycle;
import org.springframework.stereotype.Component;

@Component
class RealtimeShutdown implements SmartLifecycle {
    private final SessionRegistry sessions;
    private volatile boolean running;

    RealtimeShutdown(SessionRegistry sessions) {
        this.sessions = sessions;
    }

    @Override
    public int getPhase() {
        return DEFAULT_PHASE - 512;
    }

    @Override
    public void start() {
        sessions.resume();
        running = true;
    }

    @Override
    public boolean isRunning() {
        return running;
    }

    @Override
    public void stop() {
        running = false;
        sessions.shutdown();
    }
}
