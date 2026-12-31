package comms.chat.internal.conversation;

import comms.organizations.MemberDirectory;
import comms.shared.UserId;
import comms.shared.WorkspaceId;
import java.util.*;
import org.springframework.stereotype.Component;

@Component
record ConversationPeople(MemberDirectory directory) {
    ConversationView attach(WorkspaceId workspace, ConversationView v) {
        return attach(workspace, List.of(v)).getFirst();
    }

    List<ConversationView> attach(WorkspaceId workspace, List<ConversationView> views) {
        var ids = new LinkedHashSet<UserId>();
        for (var v : views) if (v.otherUserId() != null) ids.add(new UserId(v.otherUserId()));
        if (ids.isEmpty()) return views;
        var active = directory.activeMembers(workspace, ids);
        var names = directory.memberNames(workspace, active);
        return views.stream()
                .map(v -> {
                    if (v.otherUserId() == null) return v;
                    var peer = new UserId(v.otherUserId());
                    return v.withOtherUser(
                            active.contains(peer)
                                    ? new Person(
                                            peer,
                                            names.get(peer).username(),
                                            names.get(peer).nickname(),
                                            Person.Status.ACTIVE)
                                    : new Person(peer, null, null, Person.Status.REMOVED));
                })
                .toList();
    }
}
