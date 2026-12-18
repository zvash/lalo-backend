package com.lalo.realtime.internal.listener;

import com.lalo.chat.events.*;
import com.lalo.realtime.internal.envelope.Envelopes;
import com.lalo.realtime.internal.fanout.FanoutPublisher;
import com.lalo.realtime.internal.fanout.FanoutPublisher.Gate;
import java.util.List;
import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

@Component
class ConversationEventsListener {
    private final Envelopes envelopes;
    private final FanoutPublisher fanout;
    private final GroupFrames groups;

    ConversationEventsListener(Envelopes envelopes, FanoutPublisher fanout, GroupFrames groups) {
        this.envelopes = envelopes;
        this.fanout = fanout;
        this.groups = groups;
    }

    @Async("listenerExecutor")
    @ApplicationModuleListener(id = "realtime.conversation-created")
    void created(ConversationCreated event) {
        if (event.kind() == ConversationKind.GROUP) {
            fanout.publish(groups.created(event), Gate.none());
            return;
        }
        fanout.publish(envelopes.created(event), event.memberIds(), Gate.none());
    }

    @Async("listenerExecutor")
    @ApplicationModuleListener(id = "realtime.conversation-read")
    void read(ConversationRead event) {
        fanout.publish(
                envelopes.read(event),
                List.of(event.userId()),
                Gate.read(event.userId(), event.conversationId(), event.lastReadSeq()));
    }
}
