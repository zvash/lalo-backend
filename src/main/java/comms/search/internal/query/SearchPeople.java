package comms.search.internal.query;

import comms.organizations.MemberDirectory;
import comms.shared.UserId;
import comms.shared.WorkspaceId;
import java.util.List;
import org.springframework.stereotype.Component;

@Component
record SearchPeople(MemberDirectory directory) {
    List<MessageResults.Person> resolve(WorkspaceId workspace, List<UserId> ids) {
        if (ids.isEmpty()) return List.of();
        var active = directory.activeMembers(workspace, ids);
        var names = directory.memberNames(workspace, active);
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
