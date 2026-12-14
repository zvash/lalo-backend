package com.lalo.organizations.internal.store;

import com.lalo.organizations.events.MemberRole;
import com.lalo.organizations.internal.organization.NewOrganization;
import com.lalo.organizations.internal.organization.OrganizationView;
import com.lalo.shared.OrgId;
import com.lalo.shared.UserId;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
public class OrganizationRepository {
    private final JdbcClient jdbc;

    OrganizationRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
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
select o.id,o.name,o.slug,o.description,o.created_at,m.role from org.organization o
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
                        MemberRole.valueOf(rs.getString(6))))
                .optional();
    }
}
