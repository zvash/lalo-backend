package com.lalo.organizations;

import com.lalo.organizations.events.*;
import com.lalo.shared.*;
import java.time.*;
import java.util.*;

public record DirectoryMember(
        UserId userId, String fullName, String displayName, String email, MemberRole role, Instant joinedAt) {
    @Override
    public String toString() {
        return "DirectoryMember[userId=" + userId.value() + ", role=" + role + "]";
    }
}
