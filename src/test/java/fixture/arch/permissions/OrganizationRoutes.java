package fixture.arch.permissions;

import comms.identity.OrgPermission;
import comms.identity.RequiresOrg;
import java.lang.annotation.*;
import org.springframework.web.bind.annotation.*;

@RestController
class OrganizationRoutes {
    @GetMapping("/v1/orgs")
    void collection() {}

    @GetMapping("/v1/orgs/{orgId}")
    void missing() {}

    @GetMapping("/v1/orgs/{orgId:[a-f0-9-]{36}}/users")
    @RequiresOrg(OrgPermission.ORG_READ)
    void guarded() {}

    @GetMapping("/v1/orgs/{id}/users")
    @RequiresOrg(OrgPermission.ORG_READ)
    void wrongName() {}

    @GetMapping("/v1/me/details")
    @RequiresOrg(OrgPermission.ORG_READ)
    void misplaced() {}

    @RestController
    @RequestMapping("/v1/orgs/{orgId}")
    static class Combined {
        @PostMapping("/composed")
        void missing() {}

        @OrgGet
        void custom() {}
    }

    @Target(ElementType.METHOD)
    @Retention(RetentionPolicy.RUNTIME)
    @RequestMapping(path = "/custom", method = RequestMethod.GET)
    @interface OrgGet {}
}
