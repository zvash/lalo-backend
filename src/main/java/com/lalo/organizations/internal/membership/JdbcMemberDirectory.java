package com.lalo.organizations.internal.membership;

import com.lalo.organizations.DirectoryMember;
import com.lalo.organizations.MemberDirectory;
import com.lalo.organizations.internal.store.MembershipRepository;
import com.lalo.shared.OrgId;
import com.lalo.shared.UserId;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Stream;
import org.springframework.stereotype.Component;

@Component
class JdbcMemberDirectory implements MemberDirectory {
    private final MembershipRepository memberships;
    private static final int PAGE = 500;

    JdbcMemberDirectory(MembershipRepository memberships) {
        this.memberships = memberships;
    }

    public boolean isActiveMember(OrgId org, UserId user) {
        return memberships
                .find(org, user)
                .filter(m -> m.status() == MemberStatus.ACTIVE)
                .isPresent();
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

    public Map<UserId, String> displayNames(OrgId org, Collection<UserId> users) {
        var ids = batch(users);
        return ids.isEmpty() ? Map.of() : memberships.displayNames(org, ids);
    }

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
