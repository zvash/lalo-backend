package comms.chat.internal.message;

import static comms.chat.internal.ChatErrorCode.*;

import comms.organizations.MemberDirectory;
import comms.shared.*;
import java.util.*;
import org.springframework.stereotype.Service;

@Service
record Recipients(MemberDirectory directory) {
    List<UserId> of(WorkspaceId workspace, List<UserId> participants, UserId sender) {
        var result = new ArrayList<UserId>();
        for (int i = 0; i < participants.size(); i += MemberDirectory.MAX_IDS) {
            var batch = participants.subList(i, Math.min(i + MemberDirectory.MAX_IDS, participants.size()));
            var active = directory.activeMembers(workspace, batch);
            batch.stream().filter(active::contains).forEach(result::add);
        }
        if (!result.contains(sender)) throw new ApiException(CONVERSATION_NOT_FOUND);
        return result;
    }
}
