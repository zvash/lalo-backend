package com.lalo.chat.internal.web;

import com.lalo.chat.internal.conversation.Person;
import com.lalo.chat.internal.group.GroupMembers;
import com.lalo.chat.internal.group.GroupRole;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.UUID;
import org.jspecify.annotations.Nullable;

record GroupMemberResponse(
        UUID userId,
        @Schema(types = {"string", "null"}) @Nullable String displayName,
        Person.Status status,
        GroupRole role,
        java.time.Instant joinedAt) {
    static GroupMemberResponse of(GroupMembers.Entry e) {
        var p = e.person();
        return new GroupMemberResponse(p.userId().value(), p.displayName(), p.status(), e.role(), e.joinedAt());
    }

    @Override
    public String toString() {
        return "GroupMemberResponse[userId=" + userId + "]";
    }
}
