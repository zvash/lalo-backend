package com.lalo.chat.internal.web;

import com.lalo.chat.events.*;
import com.lalo.chat.internal.conversation.Person;
import com.lalo.chat.internal.group.*;
import com.lalo.identity.*;
import com.lalo.shared.*;
import io.swagger.v3.oas.annotations.*;
import io.swagger.v3.oas.annotations.media.*;
import jakarta.validation.constraints.*;
import java.util.*;
import org.jspecify.annotations.Nullable;
import org.springframework.http.*;
import org.springframework.web.bind.annotation.*;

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
