package comms.realtime.internal.listener;

import comms.chat.events.*;
import comms.realtime.internal.envelope.Envelopes;
import comms.realtime.internal.fanout.FanoutPublisher;
import comms.realtime.internal.fanout.FanoutPublisher.Gate;
import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

@Component
class MessageEventsListener {
    private final Envelopes envelopes;
    private final FanoutPublisher fanout;

    MessageEventsListener(Envelopes envelopes, FanoutPublisher fanout) {
        this.envelopes = envelopes;
        this.fanout = fanout;
    }

    @Async("listenerExecutor")
    @ApplicationModuleListener(id = "realtime.message-posted")
    void posted(MessagePosted event) {
        fanout.publish(
                envelopes.posted(event),
                event.participantIds(),
                Gate.message(event.messageId(), event.version(), false));
    }

    @Async("listenerExecutor")
    @ApplicationModuleListener(id = "realtime.message-edited")
    void edited(MessageEdited event) {
        fanout.publish(
                envelopes.edited(event),
                event.participantIds(),
                Gate.message(event.messageId(), event.version(), true));
    }

    @Async("listenerExecutor")
    @ApplicationModuleListener(id = "realtime.message-deleted")
    void deleted(MessageDeleted event) {
        fanout.publish(
                envelopes.deleted(event),
                event.participantIds(),
                Gate.message(event.messageId(), event.version(), true));
    }
}
