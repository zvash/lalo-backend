package fixture.organizations;

import comms.identity.spi.*;
import comms.shared.*;
import org.springframework.jdbc.core.simple.JdbcClient;

public record MembershipRows(JdbcClient jdbc) {
    public void profile(UserId user) {
        jdbc.sql("""
insert into org.user_profile(user_id,email,full_name,display_name,time_zone,locale)
values (?,?,'Fixture User','Fixture','UTC','en') on conflict(user_id) do nothing
""").params(user.value(), user.value() + "@fixture.test").update();
    }

    public void put(comms.shared.WorkspaceId workspace, UserId user, OrganizationRole role, MembershipStatus status) {
        put(new OrgId(workspace.value()), user, role, status);
    }

    public void organizationStatus(comms.shared.WorkspaceId workspace, String status) {
        organizationStatus(new OrgId(workspace.value()), status);
    }

    public void put(OrgId org, UserId user, OrganizationRole role, MembershipStatus status) {
        profile(user);
        jdbc.sql("""
insert into org.organization(id,slug,name,created_by) values(?,?,'Fixture',?) on conflict(id) do nothing
""")
                .params(org.value(), "t-" + org.value().toString().replace("-", ""), user.value())
                .update();
        jdbc.sql("""
insert into org.membership(org_id,user_id,role,status,ended_at,ended_by,username)
values(?,?,?,?,case when ? then null else now() end,?,'fx-'||right(replace(?::text,'-',''),29))
on conflict(org_id,user_id) do update set role=excluded.role,status=excluded.status,ended_at=excluded.ended_at,ended_by=excluded.ended_by
""")
                .params(
                        org.value(),
                        user.value(),
                        role.name(),
                        status.name(),
                        status == MembershipStatus.ACTIVE,
                        status == MembershipStatus.LEFT ? user.value() : null,
                        user.value())
                .update();
    }

    public void organizationStatus(OrgId org, String status) {
        jdbc.sql("update org.organization set status=?,deleted_at=case when ?='DELETING' then now() end where id=?")
                .params(status, status, org.value())
                .update();
    }
}
