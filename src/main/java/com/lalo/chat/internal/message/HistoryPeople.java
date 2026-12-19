package com.lalo.chat.internal.message;

import com.lalo.chat.internal.conversation.Person;
import com.lalo.chat.internal.group.SystemEvents;
import com.lalo.organizations.MemberDirectory;
import com.lalo.shared.OrgId;
import com.lalo.shared.UserId;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import org.springframework.stereotype.Component;

@Component
public record HistoryPeople(MemberDirectory directory) {
    public List<Person> resolve(OrgId org, Collection<UserId> users) {
        var ids = List.copyOf(new LinkedHashSet<>(users));
        var result = new ArrayList<Person>();
        for (int i = 0; i < ids.size(); i += 1000) {
            var batch = ids.subList(i, Math.min(ids.size(), i + 1000));
            var active = directory.activeMembers(org, new LinkedHashSet<>(batch));
            var names = directory.memberNames(org, active);
            for (var id : batch)
                result.add(
                        active.contains(id)
                                ? new Person(
                                        id,
                                        names.get(id).username(),
                                        names.get(id).nickname(),
                                        Person.Status.ACTIVE)
                                : new Person(id, null, null, Person.Status.REMOVED));
        }
        return List.copyOf(result);
    }

    List<Person> page(OrgId org, List<MessageView> messages) {
        var ids = new LinkedHashSet<UserId>();
        for (var row : messages) {
            if (row.senderId() != null) ids.add(new UserId(row.senderId()));
            if (row.systemEvent() != null) {
                var event = SystemEvents.read(row.systemEvent());
                if (event.actorId() != null) ids.add(event.actorId());
                ids.addAll(event.userIds());
            }
        }
        return resolve(org, ids);
    }
}
