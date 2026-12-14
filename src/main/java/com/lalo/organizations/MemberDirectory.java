package com.lalo.organizations;

import com.lalo.organizations.events.*;
import com.lalo.shared.*;
import java.time.*;
import java.util.*;
import java.util.stream.Stream;

/** Current organization membership for other modules (TRD 6.3). Reads current data on every call. */
public interface MemberDirectory {
    int MAX_IDS = 1_000;

    boolean isActiveMember(OrgId orgId, UserId userId);

    /** The given users who are active members now. Throws IllegalArgumentException above MAX_IDS. */
    Set<UserId> activeMembers(OrgId orgId, Collection<UserId> userIds);

    /** Display names of the given users who are or were members of this organization. Others are absent. */
    Map<UserId, String> displayNames(OrgId orgId, Collection<UserId> userIds);

    /** Active members in user ID order. Reads pages of 500 lazily, needs no open transaction. */
    Stream<DirectoryMember> streamMembers(OrgId orgId);
}
