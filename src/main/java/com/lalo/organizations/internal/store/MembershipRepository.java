package com.lalo.organizations.internal.store;

import com.lalo.organizations.DirectoryMember;
import com.lalo.organizations.MemberName;
import com.lalo.organizations.events.MemberRole;
import com.lalo.organizations.internal.membership.MemberStatus;
import com.lalo.organizations.internal.membership.MemberView;
import com.lalo.organizations.internal.membership.MyOrganization;
import com.lalo.organizations.internal.membership.MyOrganizationPosition;
import com.lalo.shared.NotTenantScoped;
import com.lalo.shared.OrgId;
import com.lalo.shared.UserId;
import java.time.Instant;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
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

    public Map<UserId, Instant> activeSince(OrgId org, Collection<UserId> users) {
        return jdbc
                .sql("""
                    select m.user_id, m.joined_at
                    from org.membership m join org.organization o on o.id = m.org_id and o.status = 'ACTIVE'
                    where m.org_id = ? and m.status = 'ACTIVE' and m.user_id = any(?)
                    """)
                .params(org.value(), users.stream().map(UserId::value).toArray(UUID[]::new))
                .query((rs, n) -> Map.entry(
                        new UserId(rs.getObject(1, UUID.class)),
                        rs.getTimestamp(2).toInstant()))
                .list()
                .stream()
                .collect(java.util.stream.Collectors.toUnmodifiableMap(Map.Entry::getKey, Map.Entry::getValue));
    }

    public record MembershipRow(MemberRole role, MemberStatus status) {}

    public Map<UserId, com.lalo.organizations.MemberName> memberNames(OrgId org, Collection<UserId> users) {
        return jdbc
                .sql("""
                    select m.user_id,m.username,m.nickname from org.membership m join org.organization o on m.org_id=o.id
                    where m.org_id=:org and o.status='ACTIVE' and m.user_id in (:ids)
                    """)
                .param("org", org.value())
                .param("ids", users.stream().map(UserId::value).toList())
                .query((rs, n) -> Map.entry(
                        new UserId(rs.getObject(1, UUID.class)), new MemberName(rs.getString(2), rs.getString(3))))
                .list()
                .stream()
                .collect(java.util.stream.Collectors.toUnmodifiableMap(Map.Entry::getKey, Map.Entry::getValue));
    }

    public List<DirectoryMember> activePage(OrgId org, @Nullable UserId after, int limit) {
        return jdbc.sql("""
            select m.user_id,m.username,m.nickname,p.email,m.role,m.joined_at
            from org.membership m join org.organization o on m.org_id=o.id join org.user_profile p using(user_id)
            where m.org_id=? and o.status='ACTIVE' and m.status='ACTIVE'
            and (?::uuid is null or m.user_id>?) order by m.user_id limit ?
            """)
                .params(org.value(), after == null ? null : after.value(), after == null ? null : after.value(), limit)
                .query(MembershipRepository::directoryMember)
                .list();
    }

    public Optional<DirectoryMember> activeMember(OrgId org, UserId user) {
        return jdbc.sql("""
            select m.user_id,m.username,m.nickname,p.email,m.role,m.joined_at
            from org.membership m join org.organization o on m.org_id=o.id join org.user_profile p using(user_id)
            where m.org_id=? and m.user_id=? and o.status='ACTIVE' and m.status='ACTIVE'
            """)
                .params(org.value(), user.value())
                .query(MembershipRepository::directoryMember)
                .optional();
    }

    private static DirectoryMember directoryMember(java.sql.ResultSet rs, int n) throws java.sql.SQLException {
        return new DirectoryMember(
                new UserId(rs.getObject(1, UUID.class)),
                rs.getString(2),
                rs.getString(3),
                rs.getString(4),
                MemberRole.valueOf(rs.getString(5)),
                rs.getTimestamp(6).toInstant());
    }

    public void insertActive(OrgId org, UserId user, MemberRole role, String username) {
        jdbc.sql("insert into org.membership(org_id,user_id,role,username) values(?,?,?,?)")
                .params(org.value(), user.value(), role.name(), username)
                .update();
    }

    @NotTenantScoped(reason = "Realtime loads the connected user's own organizations (TRD 10.1).")
    public Map<UserId, Set<OrgId>> activeOrganizationIds(Collection<UserId> users) {
        Map<UserId, Set<OrgId>> result = new HashMap<>();
        users.forEach(user -> result.put(user, new HashSet<>()));
        jdbc.sql("""
            select m.user_id, m.org_id
            from org.membership m join org.organization o on o.id = m.org_id
            where m.user_id = any(:ids) and m.status = 'ACTIVE' and o.status = 'ACTIVE'
            """)
                .param("ids", users.stream().map(UserId::value).toArray(UUID[]::new))
                .query(rs -> {
                    var user = new UserId(rs.getObject(1, UUID.class));
                    result.get(user).add(new OrgId(rs.getObject(2, UUID.class)));
                });
        result.replaceAll((user, orgs) -> Set.copyOf(orgs));
        return Map.copyOf(result);
    }

    @NotTenantScoped(reason = "USR-04 lists only the authenticated user's active organizations.")
    public List<MyOrganization> activeOrganizations(UserId user, @Nullable MyOrganizationPosition after, int limit) {
        var time = after == null ? null : java.sql.Timestamp.from(after.joinedAt());
        return jdbc.sql("""
            select m.org_id,o.name,o.slug,m.role,m.joined_at,m.username,m.nickname from org.membership m
            join org.organization o on o.id=m.org_id
            where m.user_id=? and m.status='ACTIVE' and o.status='ACTIVE'
            and (?::timestamptz is null or (m.joined_at,m.org_id)>(?,?))
            order by m.joined_at,m.org_id limit ?
            """)
                .params(user.value(), time, time, after == null ? null : after.id(), limit)
                .query((rs, n) -> new MyOrganization(
                        rs.getObject(1, UUID.class),
                        rs.getString(2),
                        rs.getString(3),
                        MemberRole.valueOf(rs.getString(4)),
                        rs.getTimestamp(5).toInstant(),
                        rs.getString(6),
                        rs.getString(7)))
                .list();
    }

    private static final String MEMBER_SELECT = """
        select m.user_id,m.username,m.nickname,p.email,m.role,m.status,m.joined_at,m.ended_at
        from org.membership m join org.user_profile p using(user_id)
        join org.organization o on o.id=m.org_id
        where m.org_id=:org and o.status='ACTIVE'
        """;

    public List<MemberView> page(OrgId org, @Nullable MemberStatus status, @Nullable UUID after, int limit) {
        return jdbc.sql(MEMBER_SELECT + """
                and (cast(:status as text) is null or m.status=:status)
                and (cast(:after as uuid) is null or m.user_id>:after)
            order by m.user_id limit :limit
            """)
                .param("org", org.value())
                .param("status", status == null ? null : status.name())
                .param("after", after)
                .param("limit", limit)
                .query(MembershipRepository::member)
                .list();
    }

    private static MemberView member(java.sql.ResultSet rs, int n) throws java.sql.SQLException {
        var ended = rs.getTimestamp(8);
        return new MemberView(
                rs.getObject(1, UUID.class),
                rs.getString(2),
                rs.getString(3),
                rs.getString(4),
                MemberRole.valueOf(rs.getString(5)),
                MemberStatus.valueOf(rs.getString(6)),
                rs.getTimestamp(7).toInstant(),
                ended == null ? null : ended.toInstant());
    }

    public Optional<MembershipRow> findActive(OrgId org, UserId user) {
        return find(org, user).filter(m -> m.status() == MemberStatus.ACTIVE);
    }

    public MemberView view(OrgId org, UserId user) {
        return jdbc.sql(MEMBER_SELECT + " and m.user_id=:user and m.status='ACTIVE'")
                .param("org", org.value())
                .param("user", user.value())
                .query(MembershipRepository::member)
                .single();
    }

    public long activeOwners(OrgId org) {
        return jdbc.sql("select count(*) from org.membership where org_id=? and role='OWNER' and status='ACTIVE'")
                .param(org.value())
                .query(Long.class)
                .single();
    }

    public void updateRole(OrgId org, UserId user, MemberRole role) {
        if (jdbc.sql("update org.membership set role=? where org_id=? and user_id=? and status='ACTIVE'")
                        .params(role.name(), org.value(), user.value())
                        .update()
                != 1) throw new IllegalStateException();
    }

    public void end(OrgId org, UserId user, MemberStatus status, UserId actor) {
        if (jdbc.sql("""
            update org.membership set status=?,ended_at=now(),ended_by=?
            where org_id=? and user_id=? and status='ACTIVE'
            """)
                        .params(status.name(), actor.value(), org.value(), user.value())
                        .update()
                != 1) throw new IllegalStateException();
    }

    public long activeCount(OrgId org) {
        return jdbc.sql("select count(*) from org.membership where org_id=? and status='ACTIVE'")
                .param(org.value())
                .query(Long.class)
                .single();
    }

    public void upsertActive(OrgId org, UserId user, MemberRole role, String username) {
        if (jdbc.sql("""
            insert into org.membership (org_id,user_id,role,joined_at,username)
            values (?,?,?,clock_timestamp(),?)
            on conflict (org_id,user_id) do update
            set role=excluded.role, status='ACTIVE', joined_at=excluded.joined_at,
                username=excluded.username,ended_at=null, ended_by=null
            where membership.status <> 'ACTIVE'
            """)
                        .params(org.value(), user.value(), role.name(), username)
                        .update()
                != 1) throw new IllegalStateException();
    }

    public boolean usernameTaken(OrgId org, String name, UserId user) {
        return jdbc.sql(
                        "select exists(select 1 from org.membership where org_id=? and username=?::public.citext and user_id<>?)")
                .params(org.value(), name, user.value())
                .query(Boolean.class)
                .single();
    }

    public Optional<MemberName> storedNames(OrgId org, UserId user) {
        return jdbc.sql(
                        "select username,nickname from org.membership where org_id=? and user_id=? and username is not null")
                .params(org.value(), user.value())
                .query((rs, i) -> new MemberName(rs.getString(1), rs.getString(2)))
                .optional();
    }

    public Set<String> usernamesLike(OrgId org, String base) {
        // Long suffixes can shorten the base. Even a ten-digit suffix leaves at least 20 base characters.
        return Set.copyOf(jdbc.sql("select username::text from org.membership where org_id=? and username::text like ?")
                .params(org.value(), base.substring(0, Math.min(20, base.length())) + "%")
                .query(String.class)
                .list());
    }

    public void updateNames(OrgId org, UserId user, MemberName next) {
        try {
            if (jdbc.sql(
                                    "update org.membership set username=?,nickname=? where org_id=? and user_id=? and status='ACTIVE'")
                            .params(next.username(), next.nickname(), org.value(), user.value())
                            .update()
                    != 1) throw new IllegalStateException();
        } catch (org.springframework.dao.DuplicateKeyException failure) {
            if (failure.getMostSpecificCause() instanceof org.postgresql.util.PSQLException sql
                    && sql.getServerErrorMessage() != null
                    && "membership_org_id_username_key"
                            .equals(sql.getServerErrorMessage().getConstraint()))
                throw new com.lalo.shared.ApiException(
                        com.lalo.organizations.internal.OrganizationsErrorCode.USERNAME_TAKEN);
            throw failure;
        }
    }
}
