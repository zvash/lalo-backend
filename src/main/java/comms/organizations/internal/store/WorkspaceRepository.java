package comms.organizations.internal.store;

import comms.organizations.events.MemberRole;
import comms.organizations.internal.membership.MyWorkspace;
import comms.shared.*;
import java.util.*;
import org.jspecify.annotations.Nullable;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class WorkspaceRepository {
    private final JdbcClient jdbc;

    WorkspaceRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<OrgId> parent(WorkspaceId workspace) {
        return jdbc.sql("""
            select w.org_id from org.workspace w join org.organization o on o.id=w.org_id
            where w.id=? and w.status='ACTIVE' and o.status='ACTIVE'
            """)
                .param(workspace.value())
                .query(UUID.class)
                .optional()
                .map(OrgId::new);
    }

    public WorkspaceId first(OrgId org) {
        return new WorkspaceId(jdbc.sql(
                        "select id from org.workspace where org_id=? and status='ACTIVE' order by created_at,id limit 1")
                .param(org.value())
                .query(UUID.class)
                .single());
    }

    public long count(OrgId org) {
        return jdbc.sql("select count(*) from org.workspace where org_id=? and status='ACTIVE'")
                .param(org.value())
                .query(Long.class)
                .single();
    }

    public boolean insert(
            OrgId org, WorkspaceId id, UserId creator, String slug, String name, @Nullable String description) {
        return jdbc.sql("""
            insert into org.workspace(id,org_id,created_by,slug,name,description,created_at)
            values(?,?,?,?,?,?,clock_timestamp()) on conflict on constraint workspace_slug_key do nothing
            """)
                        .params(id.value(), org.value(), creator.value(), slug, name, description)
                        .update()
                == 1;
    }

    public String name(WorkspaceId id) {
        return jdbc.sql("select name from org.workspace where id=?")
                .param(id.value())
                .query(String.class)
                .single();
    }

    public void change(WorkspaceId id, String name, @Nullable String description) {
        jdbc.sql("""
            update org.workspace set name=?,description=?,updated_at=clock_timestamp()
            where id=? and (name::text,description) is distinct from (?,?)
            """).params(name, description, id.value(), name, description).update();
    }

    @NotTenantScoped(reason = "USR-04 lists only the authenticated user's active workspaces.")
    public List<MyWorkspace> mine(UserId user) {
        return jdbc.sql("""
            select w.id,o.id,o.name,w.name,w.slug,m.role,a.role,m.username,m.full_name,m.display_name
            from org.workspace_member m join org.workspace w on w.id=m.workspace_id
            join org.organization o on o.id=m.org_id
            join org.organization_member a on a.org_id=m.org_id and a.user_id=m.user_id
            where m.user_id=? and m.status='ACTIVE' and a.status='ACTIVE' and w.status='ACTIVE' and o.status='ACTIVE'
            """)
                .param(user.value())
                .query((r, n) -> new MyWorkspace(
                        r.getObject(1, UUID.class),
                        r.getObject(2, UUID.class),
                        r.getString(3),
                        r.getString(4),
                        r.getString(5),
                        MemberRole.valueOf(r.getString(6)),
                        MemberRole.valueOf(r.getString(7)),
                        r.getString(8),
                        r.getString(9),
                        r.getString(10)))
                .list();
    }

    @NotTenantScoped(reason = "Search rebuilds one active workspace at a time.")
    public List<WorkspaceId> activeIds(@Nullable WorkspaceId after, int limit) {
        var id = after == null ? null : after.value();
        return jdbc.sql("""
            select w.id from org.workspace w join org.organization o on o.id=w.org_id
            where w.status='ACTIVE' and o.status='ACTIVE' and (?::uuid is null or w.id>?) order by w.id limit ?
            """).params(id, id, limit).query(UUID.class).list().stream()
                .map(WorkspaceId::new)
                .toList();
    }
}
