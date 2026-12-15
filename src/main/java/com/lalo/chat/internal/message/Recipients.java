package com.lalo.chat.internal.message;

import static com.lalo.chat.internal.ChatErrorCode.*;

import com.lalo.organizations.MemberDirectory;
import com.lalo.shared.*;
import java.util.*;
import org.springframework.stereotype.Service;

@Service
record Recipients(MemberDirectory directory) {
    List<UserId> of(OrgId org, List<UserId> participants, UserId sender) {
        var result = new ArrayList<UserId>();
        for (int i = 0; i < participants.size(); i += MemberDirectory.MAX_IDS) {
            var batch = participants.subList(i, Math.min(i + MemberDirectory.MAX_IDS, participants.size()));
            var active = directory.activeMembers(org, batch);
            batch.stream().filter(active::contains).forEach(result::add);
        }
        if (!result.contains(sender)) throw new ApiException(CONVERSATION_NOT_FOUND);
        return result;
    }
}
