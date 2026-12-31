package comms.organizations.internal.membership;

import comms.organizations.DirectoryMember;
import comms.organizations.MemberDirectory;
import comms.organizations.internal.store.MembershipRepository;
import comms.organizations.internal.store.WorkspaceLock;
import comms.organizations.internal.store.WorkspaceRepository;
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
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Component
class JdbcMemberDirectory implements MemberDirectory {
    private final MembershipRepository memberships;
    private static final int PAGE = 500;

    private final WorkspaceRepository organizations;
    private final WorkspaceLock locks;

    JdbcMemberDirectory(MembershipRepository memberships, WorkspaceRepository organizations, WorkspaceLock locks) {
        this.locks = locks;
        this.organizations = organizations;
        this.memberships = memberships;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public boolean lockActiveWorkspace(WorkspaceId workspace) {
        return locks.shared(workspace);
    }

    public boolean isActiveWorkspace(WorkspaceId workspace) {
        return organizations.parent(workspace).isPresent();
    }

    public boolean isActiveMember(WorkspaceId workspace, UserId user) {
        return memberships.activeMember(workspace, user).isPresent();
    }

    @Override
    public Set<WorkspaceId> activeWorkspaces(UserId userId) {
        return activeWorkspaces(Set.of(userId)).get(userId);
    }

    @Override
    public Map<UserId, Set<WorkspaceId>> activeWorkspaces(Collection<UserId> userIds) {
        var ids = batch(userIds);
        return ids.isEmpty() ? Map.of() : memberships.activeWorkspaceIds(ids);
    }

    private static Set<UserId> batch(Collection<UserId> users) {
        var ids = Set.copyOf(users);
        if (ids.size() > MAX_IDS) throw new IllegalArgumentException("Too many users.");
        return ids;
    }

    public Set<UserId> activeMembers(WorkspaceId workspace, Collection<UserId> users) {
        var ids = batch(users);
        return ids.isEmpty() ? Set.of() : memberships.active(workspace, ids);
    }

    public Map<UserId, Instant> activeMembersSince(WorkspaceId workspace, Collection<UserId> users) {
        var ids = batch(users);
        return ids.isEmpty() ? Map.of() : memberships.activeSince(workspace, ids);
    }

    public Map<UserId, comms.organizations.MemberName> memberNames(WorkspaceId workspace, Collection<UserId> users) {
        var ids = batch(users);
        return ids.isEmpty() ? Map.of() : memberships.memberNames(workspace, ids);
    }

    public Optional<DirectoryMember> findActive(WorkspaceId workspace, UserId user) {
        return memberships.activeMember(workspace, user);
    }

    @Override
    public List<WorkspaceId> workspaces(@Nullable WorkspaceId after, int limit) {
        return organizations.activeIds(after, limit);
    }

    @Override
    public Stream<DirectoryMember> streamMembers(WorkspaceId workspaceId) {

        return Stream.of(workspaceId).flatMap(id -> Stream.iterate(
                        memberships.activePage(id, null, PAGE),
                        page -> !page.isEmpty(),
                        page -> page.size() < PAGE
                                ? List.of()
                                : memberships.activePage(id, page.getLast().userId(), PAGE))
                .flatMap(List::stream));
    }
}
