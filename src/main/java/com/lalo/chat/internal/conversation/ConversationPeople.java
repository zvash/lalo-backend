package com.lalo.chat.internal.conversation;

import com.lalo.organizations.MemberDirectory;
import com.lalo.shared.OrgId;
import com.lalo.shared.UserId;
import java.util.*;
import org.springframework.stereotype.Component;

@Component
record ConversationPeople(MemberDirectory directory) {
    ConversationView attach(OrgId org, ConversationView v) {
        return attach(org, List.of(v)).getFirst();
    }

    List<ConversationView> attach(OrgId org, List<ConversationView> views) {
        var ids = new LinkedHashSet<UserId>();
        for (var v : views) if (v.otherUserId() != null) ids.add(new UserId(v.otherUserId()));
        if (ids.isEmpty()) return views;
        var active = directory.activeMembers(org, ids);
        var names = directory.displayNames(org, active);
        return views.stream()
                .map(v -> {
                    if (v.otherUserId() == null) return v;
                    var peer = new UserId(v.otherUserId());
                    return v.withOtherUser(
                            active.contains(peer)
                                    ? new Person(peer, names.get(peer), Person.Status.ACTIVE)
                                    : new Person(peer, null, Person.Status.REMOVED));
                })
                .toList();
    }
}
