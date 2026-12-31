package comms.identity.internal.access;

import static org.assertj.core.api.Assertions.*;

import comms.identity.*;
import comms.identity.RequiresWorkspace;
import comms.shared.*;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.*;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerMapping;

class PermissionInterceptorTests {
    @RestController
    static class Routes {
        public void plain() {}

        @RequiresOrg(OrgPermission.AUDIT_READ)
        public void guarded() {}

        @RequiresWorkspace(WorkspacePermission.CHAT_USE)
        public void content() {}
    }

    static class Principal extends TestingAuthenticationToken implements UserPrincipal {
        final UserId id = new UserId(UUID.randomUUID());

        Principal() {
            super("probe", "", "ROLE_USER");
        }

        public UserId userId() {
            return id;
        }
    }

    final Principal user = new Principal();
    final UUID org = UUID.randomUUID();
    final MockHttpServletRequest request = new MockHttpServletRequest();
    final List<Object> checks = new ArrayList<>();
    final PermissionInterceptor guard = new PermissionInterceptor(new AccessPolicy() {
        public void check(UserId u, WorkspaceId w, WorkspacePermission p) {
            checks.addAll(List.of(u, w, p));
        }

        public boolean allows(UserId u, WorkspaceId w, WorkspacePermission p) {
            throw new AssertionError();
        }

        public void check(UserId u, OrgId o, OrgPermission p) {
            checks.addAll(List.of(u, o, p));
        }

        public boolean allows(UserId u, OrgId o, OrgPermission p) {
            throw new AssertionError();
        }
    });

    boolean handle(String name, String route) throws Exception {
        request.setAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE, route);
        return guard.preHandle(request, new MockHttpServletResponse(), new HandlerMethod(new Routes(), name));
    }

    @Test
    void workspaceGuard() throws Exception {
        var route = "/v1/workspaces/{workspaceId}";
        request.setUserPrincipal(user);
        request.setAttribute(HandlerMapping.URI_TEMPLATE_VARIABLES_ATTRIBUTE, Map.of("workspaceId", org.toString()));
        assertThatThrownBy(() -> handle("guarded", route)).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> handle("plain", route)).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> handle("content", "/v1/workspaces/{orgId}")).isInstanceOf(IllegalStateException.class);
        assertThat(handle("content", route)).isTrue();
        assertThat(checks).containsExactly(user.id, new WorkspaceId(org), WorkspacePermission.CHAT_USE);
    }

    @Test
    void skipsOtherRoutes() throws Exception {
        assertThat(guard.preHandle(request, new MockHttpServletResponse(), new Object()))
                .isTrue();
        assertThat(handle("plain", "/v1/orgs")).isTrue();
        assertThat(checks).isEmpty();
    }

    @Test
    void invalidMappings() {
        request.setUserPrincipal(user);
        assertThatThrownBy(() -> handle("plain", "/v1/orgs/{orgId}")).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> handle("guarded", "/v1/orgs/{id}/{orgId}")).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(() -> handle("guarded", "/v1/orgs/{orgId}")).isInstanceOf(IllegalStateException.class);
        assertThat(checks).isEmpty();
    }

    @Test
    void validatesBeforePolicy() throws Exception {
        var route = "/v1/orgs/{orgId:[a-fA-F0-9-]{36}}";
        assertThatThrownBy(() -> handle("guarded", route)).hasMessage("UNAUTHENTICATED");
        request.setUserPrincipal(user);
        request.setAttribute(HandlerMapping.URI_TEMPLATE_VARIABLES_ATTRIBUTE, Map.of("orgId", "1-2-3-4-5"));
        assertThatThrownBy(() -> handle("guarded", route)).isInstanceOfSatisfying(ApiException.class, e -> {
            assertThat(e.getMessage()).isEqualTo("VALIDATION_FAILED");
            assertThat(e.properties().get("errors"))
                    .isEqualTo(List.of(new FieldViolation("orgId", "INVALID_FORMAT", "Use the correct format.")));
        });
        assertThat(checks).isEmpty();
        request.setAttribute(
                HandlerMapping.URI_TEMPLATE_VARIABLES_ATTRIBUTE,
                Map.of("orgId", org.toString().toUpperCase(Locale.ROOT)));
        assertThat(handle("guarded", route)).isTrue();
        assertThat(checks).containsExactly(user.id, new OrgId(org), OrgPermission.AUDIT_READ);
    }
}
