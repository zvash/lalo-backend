package com.lalo.chat.internal.group;

import com.lalo.chat.internal.ChatErrorCode;
import com.lalo.organizations.MemberDirectory;
import com.lalo.shared.ApiException;
import com.lalo.shared.FieldViolation;
import com.lalo.shared.OrgId;
import com.lalo.shared.UserId;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.springframework.stereotype.Component;

@Component
record Admission(MemberDirectory directory) {
    List<UserId> eligible(OrgId org, List<UserId> users) {
        var result = new ArrayList<UserId>();
        for (int i = 0; i < users.size(); i += MemberDirectory.MAX_IDS) {
            var batch = users.subList(i, Math.min(users.size(), i + MemberDirectory.MAX_IDS));
            var active = directory.activeMembers(org, batch);
            batch.stream().filter(active::contains).forEach(result::add);
        }
        return List.copyOf(result);
    }

    void check(OrgId org, String field, List<UserId> users) {
        var rejected = new HashSet<>(users);
        rejected.removeAll(eligible(org, users));
        reject(field, users, rejected, ChatErrorCode.NOT_ACTIVE_MEMBERS);
    }

    static void reject(String field, List<UserId> users, Set<UserId> rejected, ChatErrorCode code) {
        var errors = new ArrayList<FieldViolation>();
        for (int i = 0; i < users.size(); i++)
            if (rejected.contains(users.get(i)))
                errors.add(new FieldViolation(field + "[" + i + "]", code.code(), code.title()));
        if (!errors.isEmpty())
            throw new ApiException(code, null, ApiException.validation(errors).properties(), null);
    }
}
