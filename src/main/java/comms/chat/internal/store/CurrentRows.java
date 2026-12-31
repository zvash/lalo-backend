package comms.chat.internal.store;

import comms.organizations.MemberDirectory;
import comms.shared.*;
import java.util.*;
import org.springframework.stereotype.Component;

@Component
final class CurrentRows {
    private final MemberDirectory directory;

    CurrentRows(MemberDirectory directory) {
        this.directory = directory;
    }

    java.sql.Timestamp since(WorkspaceId workspace, UserId user) {
        var start = directory.activeMembersSince(workspace, List.of(user)).get(user);
        return start == null ? null : java.sql.Timestamp.from(start);
    }

    List<UserId> filter(WorkspaceId workspace, List<ConversationMemberRepository.Member> rows) {
        var result = new ArrayList<UserId>();
        for (int i = 0; i < rows.size(); i += MemberDirectory.MAX_IDS) {
            var batch = rows.subList(i, Math.min(rows.size(), i + MemberDirectory.MAX_IDS));
            var starts = directory.activeMembersSince(
                    workspace, batch.stream().map(m -> new UserId(m.userId())).toList());
            for (var row : batch) {
                var user = new UserId(row.userId());
                var start = starts.get(user);
                if (start != null && !row.joinedAt().isBefore(start)) result.add(user);
            }
        }
        return List.copyOf(result);
    }
}
