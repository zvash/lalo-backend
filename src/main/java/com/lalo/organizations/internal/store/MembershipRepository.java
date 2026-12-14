package com.lalo.organizations.internal.store;

import com.lalo.organizations.DirectoryMember;
import com.lalo.organizations.events.*;
import com.lalo.organizations.internal.membership.MemberStatus;
import com.lalo.shared.*;
import java.time.*;
import java.util.*;
import org.jspecify.annotations.Nullable;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class MembershipRepository {
    private final JdbcClient jdbc;

    MembershipRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** Empty for unknown and hidden organizations and for users who never joined (m7 Q7c). Never cached. */
    public Optional<MembershipRow> find(OrgId org, UserId user) {
        return jdbc.sql("""
                select m.role, m.status
                from org.membership m join org.organization o on o.id = m.org_id
                where m.org_id = ? and m.user_id = ? and o.status = 'ACTIVE'
                """)
                .params(org.value(), user.value())
                .query((rs, n) ->
                        new MembershipRow(MemberRole.valueOf(rs.getString(1)), MemberStatus.valueOf(rs.getString(2))))
                .optional();
    }

    /** At most MemberDirectory.MAX_IDS distinct IDs (checked by the caller). */
    public Set<UserId> active(OrgId org, Collection<UserId> users) {
        return Set.copyOf(jdbc.sql("""
                select m.user_id
                from org.membership m join org.organization o on o.id = m.org_id
                where m.org_id = :org and o.status = 'ACTIVE' and m.status = 'ACTIVE' and m.user_id in (:ids)
                """)
                .param("org", org.value())
                .param("ids", users.stream().map(UserId::value).toList())
                .query((rs, n) -> new UserId(rs.getObject(1, UUID.class)))
                .list());
    }

    public record MembershipRow(MemberRole role, MemberStatus status) {}

    public Map<UserId, String> displayNames(OrgId org, Collection<UserId> users) {
        return jdbc
                .sql("""
select m.user_id,p.display_name from org.membership m join org.organization o on m.org_id=o.id
join org.user_profile p using(user_id)
where m.org_id=:org and o.status='ACTIVE' and m.user_id in (:ids)
""")
                .param("org", org.value())
                .param("ids", users.stream().map(UserId::value).toList())
                .query((rs, n) -> Map.entry(new UserId(rs.getObject(1, UUID.class)), rs.getString(2)))
                .list()
                .stream()
                .collect(java.util.stream.Collectors.toUnmodifiableMap(Map.Entry::getKey, Map.Entry::getValue));
    }

    public List<DirectoryMember> activePage(OrgId org, @Nullable UserId after, int limit) {
        return jdbc.sql("""
select m.user_id,p.full_name,p.display_name,p.email,m.role,m.joined_at
from org.membership m join org.organization o on m.org_id=o.id join org.user_profile p using(user_id)
where m.org_id=? and o.status='ACTIVE' and m.status='ACTIVE'
and (?::uuid is null or m.user_id>?) order by m.user_id limit ?
""")
                .params(org.value(), after == null ? null : after.value(), after == null ? null : after.value(), limit)
                .query((rs, n) -> new DirectoryMember(
                        new UserId(rs.getObject(1, UUID.class)),
                        rs.getString(2),
                        rs.getString(3),
                        rs.getString(4),
                        MemberRole.valueOf(rs.getString(5)),
                        rs.getTimestamp(6).toInstant()))
                .list();
    }
}
