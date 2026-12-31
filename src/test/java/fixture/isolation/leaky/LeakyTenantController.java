package fixture.isolation.leaky;

import comms.identity.*;
import comms.identity.internal.IdentityErrorCode;
import comms.organizations.internal.OrganizationsErrorCode;
import comms.shared.ApiException;
import io.swagger.v3.oas.annotations.Hidden;
import java.util.*;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.web.bind.annotation.*;

@RestController
class LeakyTenantController {
    private final JdbcClient jdbc;

    LeakyTenantController(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    record Member(String displayName, String email) {}

    record Organization(String name) {}

    @GetMapping("/v1/orgs/{orgId}/isolation-leak/members/{userId}")
    @RequiresOrg(OrgPermission.ORG_READ)
    Member member(@PathVariable UUID orgId, @PathVariable UUID userId) {
        return jdbc.sql("select full_name as display_name,email from org.user_profile where user_id=?")
                .param(userId)
                .query(Member.class)
                .optional()
                .orElseThrow(() -> new ApiException(OrganizationsErrorCode.MEMBER_NOT_FOUND));
    }

    @GetMapping("/v1/isolation-leak/{orgId}")
    Organization organization(@PathVariable UUID orgId) {
        return jdbc.sql("select name from org.organization where id=?")
                .param(orgId)
                .query((r, i) -> new Organization(r.getString(1)))
                .optional()
                .orElseThrow(() -> new ApiException(IdentityErrorCode.ORGANIZATION_NOT_FOUND));
    }

    @GetMapping("/v1/orgs/{orgId}/isolation-leak/unguarded")
    Map<String, String> unguarded(@PathVariable UUID orgId) {
        return Map.of();
    }

    @GetMapping("/v1/orgs/{orgId}/isolation-leak/unlisted")
    @RequiresOrg(OrgPermission.ORG_READ)
    Map<String, String> unlisted(@PathVariable UUID orgId) {
        return Map.of();
    }

    @Hidden
    @GetMapping("/v1/hidden")
    Map<String, String> hidden() {
        return Map.of();
    }
}
