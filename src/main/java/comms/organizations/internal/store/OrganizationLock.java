package comms.organizations.internal.store;

import comms.organizations.internal.organization.LockedOrganization;
import comms.shared.OrgId;
import java.util.Optional;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
@org.springframework.transaction.annotation.Transactional(
        propagation = org.springframework.transaction.annotation.Propagation.MANDATORY)
public class OrganizationLock {
    private final JdbcClient jdbc;

    private final io.micrometer.core.instrument.Timer writeWait;

    OrganizationLock(
            JdbcClient jdbc,
            io.micrometer.core.instrument.MeterRegistry meters,
            org.springframework.core.env.Environment env) {
        writeWait = env.matchesProfiles("local") && env.getProperty("comms.load.timings", Boolean.class, false)
                ? meters.timer("comms.load.lock.wait", "lock", "organization-write")
                : null;
        this.jdbc = jdbc;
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

    public boolean invitation(OrgId org, UUID id) {
        return jdbc.sql("select id from org.invitation where org_id=? and id=? for update")
                .params(org.value(), id)
                .query(UUID.class)
                .optional()
                .isPresent();
    }
}
