package comms.realtime.internal.listener;

import comms.chat.events.*;
import comms.realtime.internal.envelope.Envelopes;
import comms.realtime.internal.fanout.FanoutPublisher.Frame;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Component;

@Component
record GroupFrames(Envelopes envelopes) {
    List<Frame> created(ConversationCreated event) {
        return List.of(
                new Frame(envelopes.created(event), event.memberIds()),
                new Frame(
                        envelopes.systemPosted(event.workspaceId(), event.conversationId(), event.systemMessage()),
                        event.memberIds()));
    }

    List<Frame> added(GroupMembersAdded event) {
        var existing = event.memberIds().stream()
                .filter(user -> !event.addedUserIds().contains(user))
                .toList();
        return List.of(
                new Frame(envelopes.joined(event), event.addedUserIds()),
                new Frame(
                        envelopes.systemPosted(event.workspaceId(), event.conversationId(), event.systemMessage()),
                        event.memberIds()),
                new Frame(envelopes.updated(event), existing));
    }

    List<Frame> removed(GroupMembersRemoved event) {
        var frames = new ArrayList<Frame>();
        frames.add(new Frame(envelopes.left(event), event.removedUserIds()));
        if (event.memberCount() == 0) return frames;
        for (var message : event.systemMessages())
            frames.add(new Frame(
                    envelopes.systemPosted(event.workspaceId(), event.conversationId(), message), event.memberIds()));
        frames.add(new Frame(envelopes.updated(event), event.memberIds()));
        return frames;
    }

    List<Frame> updated(GroupUpdated event) {
        return List.of(
                new Frame(
                        envelopes.systemPosted(event.workspaceId(), event.conversationId(), event.systemMessage()),
                        event.memberIds()),
                new Frame(envelopes.updated(event), event.memberIds()));
    }
}
