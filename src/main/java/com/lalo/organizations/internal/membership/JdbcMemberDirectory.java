package com.lalo.organizations.internal.membership;

import com.lalo.organizations.DirectoryMember;
import com.lalo.organizations.MemberDirectory;
import com.lalo.organizations.internal.store.MembershipRepository;
import com.lalo.organizations.internal.store.OrganizationRepository;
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
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

@Component
class JdbcMemberDirectory implements MemberDirectory {
    private final MembershipRepository memberships;
    private static final int PAGE = 500;

    private final OrganizationRepository organizations;

    JdbcMemberDirectory(MembershipRepository memberships, OrganizationRepository organizations) {
        this.organizations = organizations;
        this.memberships = memberships;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public boolean lockActiveOrganization(OrgId org) {
        return organizations.lockShared(org);
    }

    public boolean isActiveOrganization(OrgId org) {
        return organizations.isActive(org);
    }

    public boolean isActiveMember(OrgId org, UserId user) {
        return memberships
                .find(org, user)
                .filter(m -> m.status() == MemberStatus.ACTIVE)
                .isPresent();
    }

    @Override
    public Set<OrgId> activeOrganizations(UserId userId) {
        return activeOrganizations(Set.of(userId)).get(userId);
    }

    @Override
    public Map<UserId, Set<OrgId>> activeOrganizations(Collection<UserId> userIds) {
        var ids = batch(userIds);
        return ids.isEmpty() ? Map.of() : memberships.activeOrganizationIds(ids);
    }

    private static Set<UserId> batch(Collection<UserId> users) {
        var ids = Set.copyOf(users);
        if (ids.size() > MAX_IDS) throw new IllegalArgumentException("Too many users.");
        return ids;
    }

    public Set<UserId> activeMembers(OrgId org, Collection<UserId> users) {
        var ids = batch(users);
        return ids.isEmpty() ? Set.of() : memberships.active(org, ids);
    }

    public Map<UserId, Instant> activeMembersSince(OrgId org, Collection<UserId> users) {
        var ids = batch(users);
        return ids.isEmpty() ? Map.of() : memberships.activeSince(org, ids);
    }

    public Map<UserId, com.lalo.organizations.MemberName> memberNames(OrgId org, Collection<UserId> users) {
        var ids = batch(users);
        return ids.isEmpty() ? Map.of() : memberships.memberNames(org, ids);
    }

    public Optional<DirectoryMember> findActive(OrgId org, UserId user) {
        return memberships.activeMember(org, user);
    }

    @Override
    public List<OrgId> organizations(@Nullable OrgId after, int limit) {
        return organizations.activeIds(after, limit);
    }

    @Override
    public Stream<DirectoryMember> streamMembers(OrgId orgId) {

        return Stream.of(orgId).flatMap(id -> Stream.iterate(
                        memberships.activePage(id, null, PAGE),
                        page -> !page.isEmpty(),
                        page -> page.size() < PAGE
                                ? List.of()
                                : memberships.activePage(id, page.getLast().userId(), PAGE))
                .flatMap(List::stream));
    }
}
