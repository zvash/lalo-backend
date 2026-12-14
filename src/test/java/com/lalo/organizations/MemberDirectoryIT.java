package com.lalo.organizations;

import static com.lalo.identity.spi.MembershipStatus.*;
import static com.lalo.identity.spi.OrganizationRole.*;
import static org.assertj.core.api.Assertions.*;

import com.lalo.identity.spi.*;
import com.lalo.shared.*;
import fixture.identity.*;
import fixture.organizations.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

@AccessWebTest
class MemberDirectoryIT {
    @Autowired
    MembershipRows rows;

    final OrgId org = new OrgId(UUID.randomUUID());
    final UserId user = new UserId(UUID.randomUUID());

    @Autowired
    MemberDirectory directory;

    @Test
    void filters() {
        var former = new UserId(UUID.randomUUID());
        var other = new UserId(UUID.randomUUID());
        rows.put(org, user, OWNER, ACTIVE);
        rows.put(org, former, ADMIN, REMOVED);
        rows.put(new OrgId(UUID.randomUUID()), other, MEMBER, ACTIVE);
        var ids = List.of(user, user, former, other);
        assertThat(directory.isActiveMember(org, user)).isTrue();
        assertThat(directory.activeMembers(org, ids)).containsExactly(user);
        assertThat(directory.displayNames(org, ids)).containsOnlyKeys(user, former);
        assertThat(directory.activeMembers(org, List.of())).isEmpty();
        assertThat(directory.displayNames(org, List.of())).isEmpty();
        assertThat(directory.activeMembers(org, Collections.nCopies(1001, user)))
                .containsExactly(user);
        rows.organizationStatus(org, "SUSPENDED");
        assertThat(directory.isActiveMember(org, user)).isFalse();
        assertThat(directory.activeMembers(org, ids)).isEmpty();
        assertThat(directory.displayNames(org, ids)).isEmpty();
        assertThat(directory.streamMembers(org)).isEmpty();
    }

    @Test
    void pages() {
        var stream = directory.streamMembers(org);
        rows.put(org, user, OWNER, ACTIVE);
        rows.jdbc().sql("""
with ids as (select uuidv7() id from generate_series(1,1200)), profiles as (
insert into org.user_profile(user_id,email,full_name,display_name,time_zone,locale)
select id,id::text||'@fixture.test','Full','Display','UTC','en' from ids returning user_id)
insert into org.membership(org_id,user_id,role) select ?,user_id,'MEMBER' from profiles
""").param(org.value()).update();
        var ids = stream.map(DirectoryMember::userId).toList();
        assertThat(ids).hasSize(1201).doesNotHaveDuplicates().isSortedAccordingTo(Comparator.comparing(id -> id.value()
                .toString()));
        assertThatIllegalArgumentException().isThrownBy(() -> directory.activeMembers(org, ids));
        assertThatIllegalArgumentException().isThrownBy(() -> directory.displayNames(org, ids));
    }
}
