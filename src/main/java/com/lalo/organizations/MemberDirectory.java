package com.lalo.organizations;

import com.lalo.shared.OrgId;
import com.lalo.shared.UserId;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;

/** Current organization membership for other modules (TRD 6.3). Reads current data on every call. */
public interface MemberDirectory {
    int MAX_IDS = 1_000;

    /** Hold a shared lock until the caller's write transaction ends. False for missing or inactive organizations.
     * Recheck access after acquiring the lock. Never upgrade it to a writer lock. */
    boolean lockActiveOrganization(OrgId orgId);

    /** Current organization status for search indexing, without checking any particular member. */
    boolean isActiveOrganization(OrgId orgId);

    boolean isActiveMember(OrgId orgId, UserId userId);

    /** Active organizations where this user is an active member. Empty for unknown users. */
    Set<OrgId> activeOrganizations(UserId userId);

    /** Includes every requested user, even those with no active organizations.
     * Throws IllegalArgumentException above MAX_IDS distinct users. */
    Map<UserId, Set<OrgId>> activeOrganizations(Collection<UserId> userIds);

    /** The given users who are active members now. Throws IllegalArgumentException above MAX_IDS. */
    Set<UserId> activeMembers(OrgId orgId, Collection<UserId> userIds);

    /**
     * Start of each current membership in an active organization. Other users are absent.
     * Requires no transaction. More than MAX_IDS distinct users causes an IllegalArgumentException.
     */
    Map<UserId, Instant> activeMembersSince(OrgId orgId, Collection<UserId> userIds);

    /** Membership names of the given users who are or were members of this organization. Others are absent. */
    Map<UserId, com.lalo.organizations.MemberName> memberNames(OrgId orgId, Collection<UserId> userIds);

    /** The active member with the data that member search indexes (TRD 11.1). Empty for everyone else. */
    Optional<DirectoryMember> findActive(OrgId orgId, UserId userId);

    /** ACTIVE organizations in ID order, strictly after the given one. Only for the search index rebuild and
     *  reconciliation, which then read one organization at a time (TRD 7.4). */
    List<OrgId> organizations(@Nullable OrgId after, int limit);

    /** Active members in user ID order. Reads pages of 500 lazily, needs no open transaction. */
    Stream<DirectoryMember> streamMembers(OrgId orgId);
}
