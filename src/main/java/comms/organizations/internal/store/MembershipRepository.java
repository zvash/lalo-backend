package comms.organizations.internal.store;

import comms.organizations.DirectoryMember;
import comms.organizations.MemberName;
import comms.organizations.events.MemberRole;
import comms.organizations.internal.membership.MemberStatus;
import comms.organizations.internal.membership.MemberView;
import comms.organizations.internal.membership.MyOrganization;
import comms.organizations.internal.membership.MyOrganizationPosition;
import comms.shared.NotTenantScoped;
import comms.shared.OrgId;
import comms.shared.UserId;
import comms.shared.WorkspaceId;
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
            from org.organization_member m join org.organization o on o.id = m.org_id
            where m.org_id = ? and m.user_id = ? and o.status = 'ACTIVE'
            """)
                .params(org.value(), user.value())
                .query((rs, n) ->
                        new MembershipRow(MemberRole.valueOf(rs.getString(1)), MemberStatus.valueOf(rs.getString(2))))
                .optional();
    }

    public Optional<MembershipRow> findActive(OrgId org, UserId user) {
        return find(org, user).filter(m -> m.status() == MemberStatus.ACTIVE);
    }

    public long activeOwners(OrgId org) {
        return jdbc.sql(
                        "select count(*) from org.organization_member where org_id=? and role='OWNER' and status='ACTIVE'")
                .param(org.value())
                .query(Long.class)
                .single();
    }

    public void updateRole(OrgId org, UserId user, MemberRole role) {
        if (jdbc.sql("update org.organization_member set role=? where org_id=? and user_id=? and status='ACTIVE'")
                        .params(role.name(), org.value(), user.value())
                        .update()
                != 1) throw new IllegalStateException();
    }

    public void end(OrgId org, UserId user, MemberStatus status, UserId actor) {
        if (jdbc.sql("""
            update org.organization_member set status=?,ended_at=clock_timestamp(),ended_by=?
            where org_id=? and user_id=? and status='ACTIVE'
            """)
                        .params(status.name(), actor.value(), org.value(), user.value())
                        .update()
                != 1) throw new IllegalStateException();
    }

    public long activeCount(OrgId org) {
        return jdbc.sql("select count(*) from org.organization_member where org_id=? and status='ACTIVE'")
                .param(org.value())
                .query(Long.class)
                .single();
    }

    public void upsertActive(OrgId org, UserId user, MemberRole role) {
        if (jdbc.sql("""
            insert into org.organization_member (org_id,user_id,role,joined_at)
            values (?,?,?,clock_timestamp())
            on conflict (org_id,user_id) do update
            set role=excluded.role, status='ACTIVE', joined_at=excluded.joined_at,
                ended_at=null, ended_by=null
            where organization_member.status <> 'ACTIVE'
            """).params(org.value(), user.value(), role.name()).update() != 1)
            throw new IllegalStateException();
    }

    @NotTenantScoped(reason = "USR-04 lists only the authenticated user's active organizations.")
    public List<MyOrganization> activeOrganizations(UserId user, @Nullable MyOrganizationPosition after, int limit) {
        var time = after == null ? null : java.sql.Timestamp.from(after.joinedAt());
        return jdbc.sql("""
            select m.org_id,o.name,o.slug,m.role,m.joined_at,wm.username,wm.display_name from org.organization_member m
            join org.organization o on o.id=m.org_id
            left join lateral (select wm.username,wm.display_name from org.workspace_member wm
                join org.workspace w on w.id=wm.workspace_id where wm.org_id=m.org_id and wm.user_id=m.user_id
                order by (wm.status='ACTIVE' and w.status='ACTIVE') desc,w.created_at,w.id limit 1) wm on true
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

    /** At most MemberDirectory.MAX_IDS distinct IDs (checked by the caller). */
    public Set<UserId> active(WorkspaceId ws, Collection<UserId> users) {
        return Set.copyOf(jdbc.sql("""
            select m.user_id
            from org.workspace_member m
            join org.workspace w on w.id=m.workspace_id and w.status='ACTIVE'
            join org.organization_member a on a.org_id=m.org_id and a.user_id=m.user_id
            join org.organization o on o.id=m.org_id
            where m.workspace_id = :ws and o.status = 'ACTIVE' and m.status = 'ACTIVE' and a.status = 'ACTIVE' and m.user_id in (:ids)
            """)
                .param("ws", ws.value())
                .param("ids", users.stream().map(UserId::value).toList())
                .query((rs, n) -> new UserId(rs.getObject(1, UUID.class)))
                .list());
    }

    public Map<UserId, Instant> activeSince(WorkspaceId ws, Collection<UserId> users) {
        return jdbc
                .sql("""
                    select m.user_id, m.joined_at
                    from org.workspace_member m
            join org.workspace w on w.id=m.workspace_id and w.status='ACTIVE'
            join org.organization_member a on a.org_id=m.org_id and a.user_id=m.user_id
            join org.organization o on o.id=m.org_id and o.status = 'ACTIVE'
                    where m.workspace_id = ? and m.status = 'ACTIVE' and a.status = 'ACTIVE' and m.user_id = any(?)
                    """)
                .params(ws.value(), users.stream().map(UserId::value).toArray(UUID[]::new))
                .query((rs, n) -> Map.entry(
                        new UserId(rs.getObject(1, UUID.class)),
                        rs.getTimestamp(2).toInstant()))
                .list()
                .stream()
                .collect(java.util.stream.Collectors.toUnmodifiableMap(Map.Entry::getKey, Map.Entry::getValue));
    }

    public record MembershipRow(MemberRole role, MemberStatus status) {}

    public Map<UserId, comms.organizations.MemberName> memberNames(WorkspaceId ws, Collection<UserId> users) {
        return jdbc
                .sql("""
                    select m.user_id,m.username,m.display_name,m.full_name from org.workspace_member m
            join org.workspace w on w.id=m.workspace_id and w.status='ACTIVE'
            join org.organization_member a on a.org_id=m.org_id and a.user_id=m.user_id
            join org.organization o on o.id=m.org_id
                    where m.workspace_id=:ws and o.status='ACTIVE' and m.user_id in (:ids)
                    """)
                .param("ws", ws.value())
                .param("ids", users.stream().map(UserId::value).toList())
                .query((rs, n) -> Map.entry(
                        new UserId(rs.getObject(1, UUID.class)),
                        new MemberName(rs.getString(2), rs.getString(3), rs.getString(4))))
                .list()
                .stream()
                .collect(java.util.stream.Collectors.toUnmodifiableMap(Map.Entry::getKey, Map.Entry::getValue));
    }

    public List<DirectoryMember> activePage(WorkspaceId ws, @Nullable UserId after, int limit) {
        return jdbc.sql("""
            select m.user_id,m.username,m.display_name,p.email,m.role,m.joined_at,m.full_name
            from org.workspace_member m
            join org.workspace w on w.id=m.workspace_id and w.status='ACTIVE'
            join org.organization_member a on a.org_id=m.org_id and a.user_id=m.user_id
            join org.organization o on o.id=m.org_id join org.user_profile p on p.user_id=m.user_id
            where m.workspace_id=? and o.status='ACTIVE' and m.status='ACTIVE' and a.status='ACTIVE'
            and (?::uuid is null or m.user_id>?) order by m.user_id limit ?
            """)
                .params(ws.value(), after == null ? null : after.value(), after == null ? null : after.value(), limit)
                .query(MembershipRepository::directoryMember)
                .list();
    }

    public Optional<DirectoryMember> activeMember(WorkspaceId ws, UserId user) {
        return jdbc.sql("""
            select m.user_id,m.username,m.display_name,p.email,m.role,m.joined_at,m.full_name
            from org.workspace_member m
            join org.workspace w on w.id=m.workspace_id and w.status='ACTIVE'
            join org.organization_member a on a.org_id=m.org_id and a.user_id=m.user_id
            join org.organization o on o.id=m.org_id join org.user_profile p on p.user_id=m.user_id
            where m.workspace_id=? and m.user_id=? and o.status='ACTIVE' and m.status='ACTIVE' and a.status='ACTIVE'
            """)
                .params(ws.value(), user.value())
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
                rs.getTimestamp(6).toInstant(),
                rs.getString(7));
    }

    @NotTenantScoped(reason = "Realtime loads the connected user's own workspaces (TRD 10.1).")
    public Map<UserId, Set<WorkspaceId>> activeWorkspaceIds(Collection<UserId> users) {
        Map<UserId, Set<WorkspaceId>> result = new HashMap<>();
        users.forEach(user -> result.put(user, new HashSet<>()));
        jdbc.sql("""
            select m.user_id, m.workspace_id
            from org.workspace_member m
            join org.workspace w on w.id=m.workspace_id and w.status='ACTIVE'
            join org.organization_member a on a.org_id=m.org_id and a.user_id=m.user_id
            join org.organization o on o.id=m.org_id
            where m.user_id = any(:ids) and m.status = 'ACTIVE' and a.status = 'ACTIVE' and o.status = 'ACTIVE'
            """)
                .param("ids", users.stream().map(UserId::value).toArray(UUID[]::new))
                .query(rs -> {
                    var user = new UserId(rs.getObject(1, UUID.class));
                    result.get(user).add(new WorkspaceId(rs.getObject(2, UUID.class)));
                });
        result.replaceAll((user, orgs) -> Set.copyOf(orgs));
        return Map.copyOf(result);
    }

    private static final String MEMBER_SELECT = """
        select m.user_id,m.username,m.display_name,p.email,a.role,m.status,m.joined_at,m.ended_at
        from org.workspace_member m
            join org.workspace w on w.id=m.workspace_id and w.status='ACTIVE'
            join org.organization_member a on a.org_id=m.org_id and a.user_id=m.user_id
            join org.organization o on o.id=m.org_id join org.user_profile p on p.user_id=m.user_id
        where m.workspace_id=:ws and o.status='ACTIVE' and (m.status<>'ACTIVE' or a.status='ACTIVE')
        """;

    public List<MemberView> page(WorkspaceId ws, @Nullable MemberStatus status, @Nullable UUID after, int limit) {
        return jdbc.sql(MEMBER_SELECT + """
                and (cast(:status as text) is null or m.status=:status)
                and (cast(:after as uuid) is null or m.user_id>:after)
            order by m.user_id limit :limit
            """)
                .param("ws", ws.value())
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

    public MemberView view(WorkspaceId ws, UserId user) {
        return jdbc.sql(MEMBER_SELECT + " and m.user_id=:user and m.status='ACTIVE'")
                .param("ws", ws.value())
                .param("user", user.value())
                .query(MembershipRepository::member)
                .single();
    }

    public Optional<comms.identity.spi.MembershipProvider.Membership> workspace(WorkspaceId ws, UserId user) {
        return jdbc.sql("""
            select a.role,a.status,m.role,m.status
            from org.workspace w join org.organization o on o.id=w.org_id
            join org.organization_member a on a.org_id=o.id and a.user_id=?
            left join org.workspace_member m on m.workspace_id=w.id and m.user_id=a.user_id
            where w.id=? and w.status='ACTIVE' and o.status='ACTIVE'
              and (m.user_id is not null or (a.status='ACTIVE' and a.role in ('OWNER','ADMIN')))
            """)
                .params(user.value(), ws.value())
                .query((r, n) -> new comms.identity.spi.MembershipProvider.Membership(
                        comms.identity.spi.OrganizationRole.valueOf(r.getString(1)),
                        comms.identity.spi.MembershipStatus.valueOf(r.getString(2)),
                        r.getString(3) == null ? null : comms.identity.spi.OrganizationRole.valueOf(r.getString(3)),
                        r.getString(4) == null ? null : comms.identity.spi.MembershipStatus.valueOf(r.getString(4))))
                .optional();
    }

    public Optional<MemberRole> activeRole(WorkspaceId ws, UserId user) {
        return jdbc.sql("""
            select m.role from org.workspace_member m join org.organization_member a using(org_id,user_id)
            where m.workspace_id=? and m.user_id=? and m.status='ACTIVE' and a.status='ACTIVE'
            """)
                .params(ws.value(), user.value())
                .query(String.class)
                .optional()
                .map(MemberRole::valueOf);
    }

    public void changeRole(WorkspaceId ws, UserId user, MemberRole role) {
        if (jdbc.sql("update org.workspace_member set role=? where workspace_id=? and user_id=? and status='ACTIVE'")
                        .params(role.name(), ws.value(), user.value())
                        .update()
                != 1) throw new IllegalStateException();
    }

    public boolean end(WorkspaceId ws, UserId user, MemberStatus status, UserId actor) {
        int count = jdbc.sql(
                        "update org.workspace_member set status=?,ended_at=clock_timestamp(),ended_by=? where workspace_id=? and user_id=? and status='ACTIVE'")
                .params(status.name(), actor.value(), ws.value(), user.value())
                .update();
        if (count == 0) return false;
        jdbc.sql("delete from org.user_group_member where workspace_id=? and user_id=?")
                .params(ws.value(), user.value())
                .update();
        return true;
    }

    public void activate(WorkspaceId ws, OrgId org, UserId user, MemberRole role, String username) {
        if (jdbc.sql("""
            insert into org.workspace_member (workspace_id,org_id,user_id,role,username,full_name)
            select ?,?,user_id,?,?,full_name from org.user_profile where user_id=?
            on conflict (workspace_id,user_id) do update
            set role=excluded.role, status='ACTIVE', joined_at=clock_timestamp(),ended_at=null, ended_by=null
            where workspace_member.status <> 'ACTIVE'
            """)
                        .params(ws.value(), org.value(), role.name(), username, user.value())
                        .update()
                != 1) throw new IllegalStateException();
    }

    public void reserve(WorkspaceId ws, UserId user, String name) {
        if (jdbc.sql(
                                "insert into org.workspace_handle(workspace_id,handle,kind,target_id) values(?,?,'USER',?) on conflict on constraint workspace_handle_pkey do nothing")
                        .params(ws.value(), name, user.value())
                        .update()
                != 1)
            throw new comms.shared.ApiException(
                    comms.organizations.internal.OrganizationsErrorCode.HANDLE_TAKEN,
                    null,
                    Map.of("workspaceId", ws.value()),
                    null);
    }

    public void release(WorkspaceId ws, UserId user, String name) {
        if (jdbc.sql(
                                "delete from org.workspace_handle where workspace_id=? and handle=?::public.citext and kind='USER' and target_id=?")
                        .params(ws.value(), name, user.value())
                        .update()
                != 1) throw new IllegalStateException();
    }

    public boolean usernameTaken(WorkspaceId ws, String name, UserId user) {
        return jdbc.sql(
                        "select exists(select from org.workspace_handle where workspace_id=? and handle=?::public.citext and (kind<>'USER' or target_id<>?))")
                .params(ws.value(), name, user.value())
                .query(Boolean.class)
                .single();
    }

    public Optional<MemberName> storedNames(WorkspaceId ws, UserId user) {
        return jdbc.sql(
                        "select username,display_name,full_name from org.workspace_member where workspace_id=? and user_id=?")
                .params(ws.value(), user.value())
                .query((rs, n) -> new MemberName(rs.getString(1), rs.getString(2), rs.getString(3)))
                .optional();
    }

    public Set<String> usernamesLike(WorkspaceId ws, String base) {
        return Set.copyOf(
                jdbc.sql("select handle::text from org.workspace_handle where workspace_id=? and handle::text like ?")
                        .params(ws.value(), base.substring(0, Math.min(18, base.length())) + "%")
                        .query(String.class)
                        .list());
    }

    public void updateNames(WorkspaceId ws, UserId user, MemberName next) {
        if (jdbc.sql(
                                "update org.workspace_member set username=?,display_name=?,full_name=? where workspace_id=? and user_id=? and status='ACTIVE'")
                        .params(next.username(), next.nickname(), next.fullName(), ws.value(), user.value())
                        .update()
                != 1) throw new IllegalStateException();
    }
}
