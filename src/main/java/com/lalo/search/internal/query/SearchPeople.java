package com.lalo.search.internal.query;

import com.lalo.organizations.MemberDirectory;
import com.lalo.shared.OrgId;
import com.lalo.shared.UserId;
import java.util.List;
import org.springframework.stereotype.Component;

@Component
record SearchPeople(MemberDirectory directory) {
    List<MessageResults.Person> resolve(OrgId org, List<UserId> ids) {
        if (ids.isEmpty()) return List.of();
        var active = directory.activeMembers(org, ids);
        var names = directory.memberNames(org, active);
        return ids.stream()
                .map(id -> {
                    var name = names.get(id);
                    return active.contains(id) && name != null
                            ? new MessageResults.Person(id, name.username(), name.nickname(), "ACTIVE")
                            : new MessageResults.Person(id, null, null, "REMOVED");
                })
                .toList();
    }
}
