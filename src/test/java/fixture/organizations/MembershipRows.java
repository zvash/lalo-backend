package fixture.organizations;

import comms.identity.spi.*;
import comms.shared.*;
import org.springframework.jdbc.core.simple.JdbcClient;

public record MembershipRows(JdbcClient jdbc) {
    public void username(WorkspaceId workspace, UserId user, String name) {
        if (jdbc.sql("""
       with h as (update org.workspace_handle set handle=? where workspace_id=? and kind='USER' and target_id=? returning workspace_id,target_id,handle)
       update org.workspace_member m set username=h.handle from h where m.workspace_id=h.workspace_id and m.user_id=h.target_id
       """).params(name, workspace.value(), user.value()).update() != 1) throw new AssertionError();
    }

    public void profile(UserId user) {
        jdbc.sql("""
insert into org.user_profile(user_id,email,full_name,time_zone,locale)
values (?,?,'Fixture User','UTC','en') on conflict(user_id) do nothing
""").params(user.value(), user.value() + "@fixture.test").update();
    }

    // A reversible mapping for synthetic fixture IDs only. Production IDs are independent.
    public static WorkspaceId workspace(OrgId org) {
        return new WorkspaceId(paired(org.value()));
    }

    public static OrgId organization(WorkspaceId workspace) {
        return new OrgId(paired(workspace.value()));
    }

    private static java.util.UUID paired(java.util.UUID id) {
        return new java.util.UUID(id.getMostSignificantBits() ^ 1, id.getLeastSignificantBits());
    }

    public void put(WorkspaceId workspace, UserId user, OrganizationRole role, MembershipStatus status) {
        put(organization(workspace), user, role, status);
    }

    public void organizationStatus(WorkspaceId workspace, String status) {
        organizationStatus(organization(workspace), status);
    }

    public void put(OrgId org, UserId user, OrganizationRole role, MembershipStatus status) {
        profile(user);
        jdbc.sql("""
insert into org.organization(id,slug,name,created_by) values(?,?,'Fixture',?) on conflict(id) do nothing
""")
                .params(org.value(), "t-" + org.value().toString().replace("-", ""), user.value())
                .update();
        jdbc.sql("""
insert into org.organization_member(org_id,user_id,role,status,ended_at,ended_by)
values(?,?,?,?,case when ? then null else now() end,?)
on conflict(org_id,user_id) do update set role=excluded.role,status=excluded.status,ended_at=excluded.ended_at,ended_by=excluded.ended_by
""")
                .params(
                        org.value(),
                        user.value(),
                        role.name(),
                        status.name(),
                        status == MembershipStatus.ACTIVE,
                        status == MembershipStatus.LEFT ? user.value() : null)
                .update();
        var ws = jdbc.sql("select id from org.workspace where org_id=? order by created_at,id limit 1")
                .param(org.value())
                .query(java.util.UUID.class)
                .optional()
                .orElse(workspace(org).value());
        jdbc.sql(
                        "insert into org.workspace(id,org_id,slug,name,created_by) values(?,?,'first','Fixture',?) on conflict(id) do nothing")
                .params(ws, org.value(), user.value())
                .update();
        jdbc.sql("""
                with reservation as (
                  insert into org.workspace_handle(workspace_id, handle, kind, target_id)
                  select ?, 'fx-'||right(replace(?::text,'-',''),27), 'USER', ?
                  where not exists (select from org.workspace_member where workspace_id=? and user_id=?)
                  returning handle)
                insert into org.workspace_member(workspace_id, user_id, org_id, role, status, ended_at, ended_by, username, full_name)
                select ?, p.user_id, m.org_id, case when m.role='OWNER' then 'ADMIN' else m.role end, m.status,
                       m.ended_at, m.ended_by, coalesce(existing.username, (select handle from reservation)), p.full_name
                from org.organization_member m join org.user_profile p using(user_id)
                left join org.workspace_member existing on existing.workspace_id=? and existing.user_id=m.user_id
                where m.org_id=? and m.user_id=?
                on conflict(workspace_id,user_id) do update set role=excluded.role,status=excluded.status,
                ended_at=excluded.ended_at,ended_by=excluded.ended_by
                """)
                .params(ws, user.value(), user.value(), ws, user.value(), ws, ws, org.value(), user.value())
                .update();
    }

    public void organizationStatus(OrgId org, String status) {
        jdbc.sql("update org.organization set status=?,deleted_at=case when ?='DELETING' then now() end where id=?")
                .params(status, status, org.value())
                .update();
    }
}
