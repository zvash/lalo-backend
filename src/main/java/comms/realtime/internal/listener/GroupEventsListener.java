package comms.realtime.internal.listener;

import comms.chat.events.*;
import comms.realtime.internal.fanout.FanoutPublisher;
import comms.realtime.internal.fanout.FanoutPublisher.Gate;
import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

@Component
class GroupEventsListener {
    private final GroupFrames groups;
    private final FanoutPublisher fanout;

    GroupEventsListener(GroupFrames groups, FanoutPublisher fanout) {
        this.groups = groups;
        this.fanout = fanout;
    }

    @Async("listenerExecutor")
    @ApplicationModuleListener(id = "realtime.group-members-added")
    void added(GroupMembersAdded event) {
        fanout.publish(groups.added(event), Gate.none());
    }

    @Async("listenerExecutor")
    @ApplicationModuleListener(id = "realtime.group-members-removed")
    void removed(GroupMembersRemoved event) {
        fanout.publish(groups.removed(event), Gate.none());
    }

    @Async("listenerExecutor")
    @ApplicationModuleListener(id = "realtime.group-updated")
    void updated(GroupUpdated event) {
        fanout.publish(groups.updated(event), Gate.none());
    }
}
