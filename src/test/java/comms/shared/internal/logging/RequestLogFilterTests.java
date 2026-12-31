package comms.shared.internal.logging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import comms.shared.UserId;
import comms.shared.UserPrincipal;
import jakarta.servlet.ServletException;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.core.Authentication;

class RequestLogFilterTests {
    private interface Caller extends Authentication, UserPrincipal {}

    @Test
    void onlyAnAuthenticatedCallerSuppliesTheRequestUserId() throws Exception {
        var request = new MockHttpServletRequest("GET", "/private");
        var response = new MockHttpServletResponse();
        var caller = mock(Caller.class);
        var id = UUID.randomUUID();
        when(caller.userId()).thenReturn(new UserId(id));
        request.setUserPrincipal(caller);
        var filter = new RequestLogFilter();
        var interceptor = new MdcInterceptor();
        when(caller.isAuthenticated()).thenReturn(true);
        filter.doFilter(request, response, (req, res) -> {
            interceptor.preHandle(request, response, this);
            assertThat(MDC.get("userId")).isEqualTo(id.toString());
        });
        assertThat(MDC.get("userId")).isNull();

        request.setUserPrincipal(null);
        filter.doFilter(request, response, (req, res) -> {
            interceptor.preHandle(request, response, this);
            assertThat(MDC.get("userId")).isNull();
        });
    }

    @Test
    void clearsRequestFieldsEvenOnFailureAndLeavesTheOuterSpanAlone() {
        var request = new MockHttpServletRequest("GET", "/private");
        var response = new MockHttpServletResponse();
        MDC.put("userId", "stale");
        try (var ignored = MDC.putCloseable("traceId", "4bf92f3577b34da6a3ce929d0e0e4736")) {
            assertThatThrownBy(() -> new RequestLogFilter().doFilter(request, response, (req, res) -> {
                        assertThat(MDC.get("route")).isEqualTo("UNMAPPED");
                        assertThat(MDC.get("userId")).isNull();
                        MDC.put("userId", "019414a0-2a7f-7c11-b7e8-0a6febdacefc");
                        MDC.put("route", "/v1/orgs/{orgId}");
                        MDC.put("workspaceId", java.util.UUID.randomUUID().toString());
                        MDC.put("orgId", "019414a0-2a7f-7c11-b7e8-0a6febdacefd");
                        response.setStatus(500);
                        throw new ServletException();
                    }))
                    .isInstanceOf(ServletException.class);
            assertThat(MDC.get("route")).isNull();
            assertThat(MDC.get("workspaceId")).isNull();
            assertThat(MDC.get("orgId")).isNull();
            assertThat(MDC.get("userId")).isNull();
            assertThat(MDC.get("traceId")).isEqualTo("4bf92f3577b34da6a3ce929d0e0e4736");
        }
    }
}
