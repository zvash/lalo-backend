package fixture.arch.bad.search;

import comms.shared.OrgId;

record LegacyTenant(OrgId id) {
    static final String FILTER = "where org_id = ?";
}
