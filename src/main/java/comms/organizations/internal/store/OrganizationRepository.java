package comms.organizations.internal.store;

import comms.organizations.events.MemberRole;
import comms.organizations.internal.organization.LockedOrganization;
import comms.organizations.internal.organization.NewOrganization;
import comms.organizations.internal.organization.OrganizationChanges;
import comms.organizations.internal.organization.OrganizationView;
import comms.shared.OrgId;
import comms.shared.UserId;
import java.util.Optional;
import java.util.UUID;
import org.postgresql.util.PSQLException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class OrganizationRepository {
    private final JdbcClient jdbc;

    private final OrganizationLock locks;

    OrganizationRepository(JdbcClient jdbc, OrganizationLock locks) {
        this.jdbc = jdbc;
        this.locks = locks;
    }

    public Optional<LockedOrganization> lock(OrgId org) {
        return locks.lock(org);
    }

    public boolean isActive(OrgId org) {
        return jdbc.sql("select exists(select 1 from org.organization where id = ? and status = 'ACTIVE')")
                .param(org.value())
                .query(Boolean.class)
                .single();
    }

    public boolean insert(OrgId id, NewOrganization org, UserId creator) {
        return jdbc.sql("""
            insert into org.organization (id, slug, name, description, created_by)
            values (?, ?, ?, ?, ?)
            on conflict on constraint organization_slug_key do nothing
            """)
                        .params(id.value(), org.slug(), org.name(), org.description(), creator.value())
                        .update()
                == 1;
    }

    public Optional<OrganizationView> view(OrgId org, UserId user) {
        return jdbc.sql("""
            select o.id,o.name,o.slug,o.description,o.created_at,m.role,wm.username,wm.display_name from org.organization o
            join org.organization_member m on m.org_id=o.id
            left join lateral (select wm.username,wm.display_name from org.workspace_member wm
                join org.workspace w on w.id=wm.workspace_id where wm.org_id=o.id and wm.user_id=m.user_id
                order by (wm.status='ACTIVE' and w.status='ACTIVE') desc,w.created_at,w.id limit 1) wm on true
            where o.id=? and m.user_id=? and o.status='ACTIVE' and m.status='ACTIVE'
            """)
                .params(org.value(), user.value())
                .query((rs, n) -> new OrganizationView(
                        rs.getObject(1, UUID.class),
                        rs.getString(2),
                        rs.getString(3),
                        rs.getString(4),
                        rs.getTimestamp(5).toInstant(),
                        MemberRole.valueOf(rs.getString(6)),
                        rs.getString(7),
                        rs.getString(8)))
                .optional();
    }

    public boolean update(OrgId org, OrganizationChanges changes) {
        try {
            jdbc.sql("""
            update org.organization set name=coalesce(:name,name),slug=coalesce(:slug::citext,slug),
                description=case when :provided then :description else description end,
                updated_at=clock_timestamp()
            where id=:org and (name is distinct from coalesce(:name,name)
                or slug is distinct from coalesce(:slug::citext,slug)
                or (:provided and description is distinct from :description))
            """)
                    .param("org", org.value())
                    .param("name", changes.name())
                    .param("slug", changes.slug())
                    .param("provided", changes.description() != null)
                    .param(
                            "description",
                            changes.description() == null
                                            || changes.description().isBlank()
                                    ? null
                                    : changes.description())
                    .update();
            return true;
        } catch (DuplicateKeyException failure) {
            if (failure.getMostSpecificCause() instanceof PSQLException pg
                    && pg.getServerErrorMessage() != null
                    && "organization_slug_key".equals(pg.getServerErrorMessage().getConstraint())) return false;
            throw failure;
        }
    }
}
