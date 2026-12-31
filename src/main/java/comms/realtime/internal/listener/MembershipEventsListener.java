package comms.realtime.internal.listener;

import comms.organizations.events.*;
import comms.realtime.internal.fanout.*;
import comms.shared.UuidV7;
import java.time.Clock;
import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

@Component
class MembershipEventsListener {
    private final FanoutPublisher fanout;
    private final UuidV7 ids;
    private final Clock clock;

    MembershipEventsListener(FanoutPublisher fanout, UuidV7 ids, Clock clock) {
        this.fanout = fanout;
        this.ids = ids;
        this.clock = clock;
    }

    @Async("listenerExecutor")
    @ApplicationModuleListener(id = "realtime.member-removed")
    void removed(MemberRemoved event) {
        String reason =
                switch (event.reason()) {
                    case LEFT, LEFT_ORGANIZATION -> "left";
                    case REMOVED, REMOVED_FROM_ORGANIZATION -> "removed";
                    case ACCOUNT_DELETED -> "accountDeleted";
                };
        fanout.control(
                event.userId(),
                new MembershipFrame(event.workspaceId().value(), ids.generateId(), clock.instant(), reason));
    }

    @Async("listenerExecutor")
    @ApplicationModuleListener(id = "realtime.member-joined")
    void joined(MemberJoined event) {
        fanout.control(
                event.userId(),
                new MembershipFrame(event.workspaceId().value(), ids.generateId(), clock.instant(), null));
    }
}
