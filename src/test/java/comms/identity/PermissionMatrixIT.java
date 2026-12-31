package comms.identity;

import static org.assertj.core.api.Assertions.assertThat;

import fixture.identity.*;
import fixture.organizations.MembershipRows;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.web.server.LocalServerPort;

@AccessWebTest
class PermissionMatrixIT {
    @Autowired
    MembershipRows memberships;

    @LocalServerPort
    int port;

    @ParameterizedTest(name = "ID-10: {0} calls {1}")
    @MethodSource("fixture.identity.PermissionMatrix#cases")
    void matrix(PermissionMatrix.Caller caller, Permission permission) {
        var req = new AccessRequests(port);
        caller.setup(memberships, req.org, req.user);
        var path = (permission instanceof WorkspacePermission
                        ? "/v1/workspaces/" + req.workspace.value() + "/probe"
                        : req.base)
                + "/permissions/" + permission;
        var result = req.get(path);
        if (caller.expected(permission).equals("OK"))
            assertThat(result.getStatusCode().value()).as(result.getBody()).isEqualTo(204);
        else AccessRequests.denied(result, path, caller.expected(permission));
    }
}
