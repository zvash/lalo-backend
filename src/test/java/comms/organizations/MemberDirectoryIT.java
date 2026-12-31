package comms.organizations;

import static comms.identity.spi.MembershipStatus.*;
import static comms.identity.spi.OrganizationRole.*;
import static org.assertj.core.api.Assertions.*;
import static org.awaitility.Awaitility.await;

import comms.identity.spi.*;
import comms.organizations.events.MemberRole;
import comms.organizations.internal.store.MembershipRepository;
import comms.organizations.internal.store.WorkspaceLock;
import comms.shared.*;
import fixture.identity.*;
import fixture.organizations.*;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.IllegalTransactionStateException;
import org.springframework.transaction.support.TransactionTemplate;

@AccessWebTest
class MemberDirectoryIT {
    @Autowired
    MembershipRows rows;

    final WorkspaceId org = new WorkspaceId(UUID.randomUUID());
    final UserId user = new UserId(UUID.randomUUID());

    @Autowired
    MemberDirectory directory;

    @Test
    void activeWorkspacesReflectCurrentMembershipAndOrganizationStatus() {
        var second = new WorkspaceId(UUID.randomUUID());
        var other = new UserId(UUID.randomUUID());
        var unknown = new UserId(UUID.randomUUID());
        rows.put(org, user, OWNER, ACTIVE);
        rows.put(second, user, MEMBER, ACTIVE);
        rows.put(second, other, OWNER, ACTIVE);
        var users = List.of(user, other, user, unknown);
        assertThat(directory.activeWorkspaces(user)).containsExactlyInAnyOrder(org, second);
        assertThat(directory.activeWorkspaces(unknown)).isEmpty();
        assertThat(directory.activeWorkspaces(users))
                .isEqualTo(Map.of(user, Set.of(org, second), other, Set.of(second), unknown, Set.of()));

        rows.put(second, user, MEMBER, LEFT);
        rows.put(org, other, MEMBER, REMOVED);
        assertThat(directory.activeWorkspaces(users))
                .isEqualTo(Map.of(user, Set.of(org), other, Set.of(second), unknown, Set.of()));

        rows.organizationStatus(org, "SUSPENDED");
        rows.organizationStatus(second, "DELETING");
        assertThat(directory.activeWorkspaces(user)).isEmpty();
        assertThat(directory.activeWorkspaces(users))
                .isEqualTo(Map.of(user, Set.of(), other, Set.of(), unknown, Set.of()));
    }

    @Test
    void activeWorkspacesLimitsDistinctUsersOnly() {
        assertThat(directory.activeWorkspaces(List.of())).isEmpty();
        var ids = new ArrayList<UserId>();
        for (int i = 0; i < 1000; i++) ids.add(new UserId(UUID.randomUUID()));
        ids.add(ids.getFirst());
        assertThat(directory.activeWorkspaces(ids)).hasSize(1000);
        assertThat(directory.activeMembersSince(org, List.of())).isEmpty();
        assertThat(directory.activeMembersSince(org, ids)).isEmpty();
        ids.add(user);
        assertThatIllegalArgumentException().isThrownBy(() -> directory.activeMembersSince(org, ids));
        assertThatIllegalArgumentException().isThrownBy(() -> directory.activeWorkspaces(ids));
    }

    @Test
    void currentMemberForTheSearchIndex() {
        assertThat(directory.findActive(org, user)).isEmpty();
        rows.put(org, user, ADMIN, ACTIVE);
        var member = directory.findActive(org, user).orElseThrow();
        assertThat(member).isEqualTo(directory.streamMembers(org).findFirst().orElseThrow());
        assertThat(member.role()).isEqualTo(MemberRole.ADMIN);
        rows.put(org, user, ADMIN, REMOVED);
        assertThat(directory.findActive(org, user)).isEmpty();
        rows.put(org, user, ADMIN, ACTIVE);
        rows.organizationStatus(org, "SUSPENDED");
        assertThat(directory.findActive(org, user)).isEmpty();
    }

    @Test
    void organizationsInIdOrderWithoutInactiveOnes() {
        var ids = java.util.stream.LongStream.rangeClosed(1, 4)
                .mapToObj(n -> new WorkspaceId(new UUID(user.value().getMostSignificantBits(), n)))
                .toList();
        ids.forEach(id -> rows.put(id, user, OWNER, ACTIVE));
        rows.organizationStatus(ids.get(2), "SUSPENDED");
        assertThat(directory.workspaces(ids.get(0), 2)).startsWith(ids.get(1)).hasSizeLessThanOrEqualTo(2);
        assertThat(directory.workspaces(ids.get(1), 1)).doesNotContain(ids.get(2));
        assertThat(directory.workspaces(null, 1)).hasSize(1);
    }

    @Test
    void membershipStartChangesOnRejoin(@Autowired MembershipRepository memberships) {
        var removed = new UserId(UUID.randomUUID());
        var ids = List.of(user, user, removed, new UserId(UUID.randomUUID()));
        rows.put(org, removed, MEMBER, REMOVED);
        rows.put(org, user, MEMBER, ACTIVE);
        var start = rows.jdbc()
                .sql("select joined_at from org.workspace_member where workspace_id=? and user_id=?")
                .params(org.value(), user.value())
                .query(java.sql.Timestamp.class)
                .single()
                .toInstant();
        assertThat(directory.activeMembersSince(org, ids)).isEqualTo(Map.of(user, start));
        assertThat(directory.activeMembersSince(new WorkspaceId(UUID.randomUUID()), ids))
                .isEmpty();
        rows.put(org, user, MEMBER, LEFT);
        assertThat(directory.activeMembersSince(org, ids)).isEmpty();
        tx.executeWithoutResult(status -> {
            organizations.lock(org).orElseThrow();
            var parent = MembershipRows.organization(org);
            memberships.upsertActive(parent, user, MemberRole.MEMBER);
            memberships.activate(
                    org,
                    parent,
                    user,
                    MemberRole.MEMBER,
                    memberships.storedNames(org, user).orElseThrow().username());
        });
        assertThat(directory.activeMembersSince(org, ids).get(user)).isAfter(start);
        rows.organizationStatus(org, "SUSPENDED");
        assertThat(directory.activeMembersSince(org, ids)).isEmpty();
    }

    @Test
    void filters() {
        var former = new UserId(UUID.randomUUID());
        var other = new UserId(UUID.randomUUID());
        rows.put(org, user, OWNER, ACTIVE);
        rows.put(org, former, ADMIN, REMOVED);
        rows.put(new WorkspaceId(UUID.randomUUID()), other, MEMBER, ACTIVE);
        var ids = List.of(user, user, former, other);
        assertThat(directory.isActiveMember(org, user)).isTrue();
        assertThat(directory.activeMembers(org, ids)).containsExactly(user);
        assertThat(directory.memberNames(org, ids))
                .containsOnlyKeys(user, former)
                .allSatisfy((id, name) -> {
                    assertThat(name.username()).startsWith("fx-");
                    assertThat(name.toString()).doesNotContain(name.username());
                });
        assertThat(directory.activeMembers(org, List.of())).isEmpty();
        assertThat(directory.memberNames(org, List.of())).isEmpty();
        assertThat(directory.activeMembers(org, Collections.nCopies(1001, user)))
                .containsExactly(user);
        rows.organizationStatus(org, "SUSPENDED");
        assertThat(directory.isActiveMember(org, user)).isFalse();
        assertThat(directory.activeMembers(org, ids)).isEmpty();
        assertThat(directory.memberNames(org, ids)).isEmpty();
        assertThat(directory.streamMembers(org)).isEmpty();
    }

    @Test
    void pages() {
        var stream = directory.streamMembers(org);
        rows.put(org, user, OWNER, ACTIVE);
        rows.jdbc()
                .sql("""
            with ids as (select uuidv7() id from generate_series(1,1200)), profiles as (
            insert into org.user_profile(user_id,email,full_name,time_zone,locale)
            select id,id::text||'@fixture.test','Full','UTC','en' from ids returning user_id)
             , members as (insert into org.organization_member(org_id,user_id,role) select ?,user_id,'MEMBER' from profiles returning user_id),
             handles as (insert into org.workspace_handle(workspace_id,handle,kind,target_id) select ?,'fx-'||right(replace(user_id::text,'-',''),27),'USER',user_id from members returning *)
             insert into org.workspace_member(workspace_id,user_id,org_id,role,username,full_name) select workspace_id,target_id,?,'MEMBER',handle,'Full' from handles
            """)
                .params(
                        MembershipRows.organization(org).value(),
                        org.value(),
                        MembershipRows.organization(org).value())
                .update();
        var ids = stream.map(DirectoryMember::userId).toList();
        assertThat(ids).hasSize(1201).doesNotHaveDuplicates().isSortedAccordingTo(Comparator.comparing(id -> id.value()
                .toString()));
        assertThatIllegalArgumentException().isThrownBy(() -> directory.activeMembers(org, ids));
        assertThatIllegalArgumentException().isThrownBy(() -> directory.memberNames(org, ids));
    }

    @Autowired
    TransactionTemplate tx;

    @Autowired
    WorkspaceLock organizations;

    @Test
    void sharedLockRequiresTransactionAndActiveOrganization() {
        assertThatThrownBy(() -> directory.lockActiveWorkspace(org))
                .isInstanceOf(IllegalTransactionStateException.class);
        tx.executeWithoutResult(
                t -> assertThat(directory.lockActiveWorkspace(org)).isFalse());
        rows.put(org, user, OWNER, ACTIVE);
        rows.organizationStatus(org, "SUSPENDED");
        tx.executeWithoutResult(
                t -> assertThat(directory.lockActiveWorkspace(org)).isFalse());
    }

    @Test
    void writerWaitsForBothReadersWhileAnotherOrganizationCanChange() throws Exception {
        var other = new WorkspaceId(UUID.randomUUID());
        rows.put(org, user, OWNER, ACTIVE);
        rows.put(other, user, OWNER, ACTIVE);
        var firstPid = new CompletableFuture<Integer>();
        var releaseFirst = new CompletableFuture<Void>();
        var writerPid = new CompletableFuture<Integer>();
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            var first = executor.submit(() -> tx.executeWithoutResult(t -> {
                assertThat(directory.lockActiveWorkspace(org)).isTrue();
                firstPid.complete(pid());
                releaseFirst.orTimeout(20, TimeUnit.SECONDS).join();
            }));
            try {
                int reader = firstPid.get(5, TimeUnit.SECONDS);
                var writer = tx.execute(second -> {
                    second.setRollbackOnly();
                    rows.jdbc().sql("set local lock_timeout='3s'").update();
                    assertThat(directory.lockActiveWorkspace(org)).isTrue();
                    var waiting = executor.submit(() -> tx.execute(t -> {
                        rows.jdbc().sql("set local lock_timeout='15s'").update();
                        assertThat(organizations.lock(other)).isPresent();
                        writerPid.complete(pid());
                        return organizations.lock(org);
                    }));
                    // PostgreSQL may wait on just one member of a shared row lock at a time.
                    int blocked = writerPid.orTimeout(5, TimeUnit.SECONDS).join();
                    awaitBlocker(blocked, reader);
                    releaseFirst.complete(null);
                    awaitBlocker(blocked, pid());
                    return waiting;
                });
                assertThat(writer.get(5, TimeUnit.SECONDS)).isPresent();
            } finally {
                releaseFirst.complete(null);
                first.get(5, TimeUnit.SECONDS);
            }
        }
    }

    private int pid() {
        return rows.jdbc().sql("select pg_backend_pid()").query(Integer.class).single();
    }

    private void awaitBlocker(int writer, int reader) {
        await().pollInSameThread().until(() -> rows.jdbc()
                .sql("select ? = any(pg_blocking_pids(?))")
                .params(reader, writer)
                .query(Boolean.class)
                .single());
    }
}
