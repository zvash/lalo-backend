package com.lalo.chat.internal.web;

import com.lalo.chat.events.*;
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

record AddMembersResponse(
        List<UUID> added,
        List<UUID> alreadyMembers,
        int memberCount,

        @Schema(
                types = {"integer", "null"},
                description = "Sequence of the system message. Null when nobody was added.")
        @Nullable
        Long seq) {
    static AddMembersResponse of(GroupService.Added a) {
        return new AddMembersResponse(
                a.added().stream().map(UserId::value).toList(),
                a.alreadyMembers().stream().map(UserId::value).toList(),
                a.memberCount(),
                a.seq());
    }
}
