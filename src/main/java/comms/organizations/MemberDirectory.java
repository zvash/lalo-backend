package comms.organizations;

import comms.shared.UserId;
import comms.shared.WorkspaceId;
import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;
import org.jspecify.annotations.Nullable;

/** Current workspace membership for other modules (TRD 6.3). Reads current data on every call. */
public interface MemberDirectory {
    int MAX_IDS = 1_000;

    /** Hold a shared lock until the caller's write transaction ends. False for missing or inactive workspaces.
     * Recheck access after acquiring the lock. Never upgrade it to a writer lock. */
    boolean lockActiveWorkspace(WorkspaceId workspaceId);

    /** Current workspace status for search indexing, without checking any particular member. */
    boolean isActiveWorkspace(WorkspaceId workspaceId);

    boolean isActiveMember(WorkspaceId workspaceId, UserId userId);

    /** Active organizations where this user is an active member. Empty for unknown users. */
    Set<WorkspaceId> activeWorkspaces(UserId userId);

    /** Includes every requested user, even those with no active workspaces.
     * Throws IllegalArgumentException above MAX_IDS distinct users. */
    Map<UserId, Set<WorkspaceId>> activeWorkspaces(Collection<UserId> userIds);

    /** The given users who are active members now. Throws IllegalArgumentException above MAX_IDS. */
    Set<UserId> activeMembers(WorkspaceId workspaceId, Collection<UserId> userIds);

    /**
     * Start of each current membership in an active workspace. Other users are absent.
     * Requires no transaction. More than MAX_IDS distinct users causes an IllegalArgumentException.
     */
    Map<UserId, Instant> activeMembersSince(WorkspaceId workspaceId, Collection<UserId> userIds);

    /** Membership names of the given users who are or were members of this workspace. Others are absent. */
    Map<UserId, comms.organizations.MemberName> memberNames(WorkspaceId workspaceId, Collection<UserId> userIds);

    /** The active member with the data that member search indexes (TRD 11.1). Empty for everyone else. */
    Optional<DirectoryMember> findActive(WorkspaceId workspaceId, UserId userId);

    /** ACTIVE workspaces in ID order, strictly after the given one. Only for the search index rebuild and
     *  reconciliation, which then read one workspace at a time (TRD 7.4). */
    List<WorkspaceId> workspaces(@Nullable WorkspaceId after, int limit);

    /** Active members in user ID order. Reads pages of 500 lazily, needs no open transaction. */
    Stream<DirectoryMember> streamMembers(WorkspaceId workspaceId);
}
