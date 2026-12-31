package comms.organizations.internal.store;

import comms.organizations.events.MemberRole;
import comms.organizations.internal.organization.LockedOrganization;
import comms.organizations.internal.organization.NewOrganization;
import comms.organizations.internal.organization.OrganizationChanges;
import comms.organizations.internal.organization.OrganizationView;
import comms.shared.NotTenantScoped;
import comms.shared.OrgId;
import comms.shared.UserId;
import comms.shared.WorkspaceId;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.postgresql.util.PSQLException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class OrganizationRepository {
    private final JdbcClient jdbc;

    private final io.micrometer.core.instrument.Timer writeWait;

    OrganizationRepository(
            JdbcClient jdbc,
            io.micrometer.core.instrument.MeterRegistry meters,
            org.springframework.core.env.Environment env) {
        writeWait = env.matchesProfiles("local") && env.getProperty("comms.load.timings", Boolean.class, false)
                ? meters.timer("comms.load.lock.wait", "lock", "organization-write")
                : null;
        this.jdbc = jdbc;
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
            select o.id,o.name,o.slug,o.description,o.created_at,m.role,m.username,m.nickname from org.organization o
            join org.membership m on m.org_id=o.id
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

    @NotTenantScoped(
            reason = "The search rebuild and reconciliation visit every organization, one at a time (TRD 7.4).")
    public List<WorkspaceId> activeIds(@Nullable WorkspaceId after, int limit) {
        var id = after == null ? null : after.value();
        return jdbc.sql("""
            select id from org.organization
            where status = 'ACTIVE' and (?::uuid is null or id > ?) order by id limit ?
            """)
                .params(id, id, limit)
                .query((rs, n) -> new WorkspaceId(rs.getObject(1, UUID.class)))
                .list();
    }

    public boolean lockShared(OrgId org) {
        return jdbc.sql("select id from org.organization where id = ? and status = 'ACTIVE' for share")
                .param(org.value())
                .query(UUID.class)
                .optional()
                .isPresent();
    }

    /** Serializes changes to one organization and its memberships (Q5). Call first in the transaction (F4). */
    public Optional<LockedOrganization> lock(OrgId org) {
        return writeWait == null ? lockRow(org) : writeWait.record(() -> lockRow(org));
    }

    private Optional<LockedOrganization> lockRow(OrgId org) {
        return jdbc.sql("""
            select id, slug from org.organization
            where id = ? and status = 'ACTIVE'
            for no key update
            """).param(org.value()).query(LockedOrganization.class).optional();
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
