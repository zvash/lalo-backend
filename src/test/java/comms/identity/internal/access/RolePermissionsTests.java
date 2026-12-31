package comms.identity.internal.access;

import static org.assertj.core.api.Assertions.assertThat;

import comms.identity.spi.OrganizationRole;
import fixture.identity.PermissionMatrix;
import java.util.Arrays;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

class RolePermissionsTests {
    @ParameterizedTest(name = "ID-10: {0}")
    @MethodSource("fixture.identity.PermissionMatrix#rows")
    void grants(PermissionMatrix.Row row) {
        for (var role : OrganizationRole.values()) {
            assertThat(RolePermissions.grants(role, row.permission())).isEqualTo(row.grants(role));
            assertThat(RolePermissions.rolesWith(row.permission()).contains(role))
                    .isEqualTo(row.grants(role));
        }
    }

    @Test
    void complete() {
        assertThat(PermissionMatrix.rows())
                .extracting(PermissionMatrix.Row::permission)
                .contains(fixture.identity.PermissionMatrix.permissions());
        for (var role : OrganizationRole.values())
            assertThat(Arrays.stream(fixture.identity.PermissionMatrix.permissions())
                            .filter(p -> RolePermissions.grants(role, p)))
                    .containsExactlyInAnyOrderElementsOf(PermissionMatrix.rows().stream()
                            .filter(r -> r.grants(role))
                            .map(PermissionMatrix.Row::permission)
                            .distinct()
                            .toList());
    }
}
