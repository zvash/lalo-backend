package com.lalo.shared.internal.logging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import jakarta.servlet.ServletException;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class RequestLogFilterTests {
    @Test
    void clearsRequestFieldsEvenOnFailureAndLeavesTheOuterSpanAlone() {
        var request = new MockHttpServletRequest("GET", "/private");
        var response = new MockHttpServletResponse();
        try (var ignored = MDC.putCloseable("traceId", "4bf92f3577b34da6a3ce929d0e0e4736")) {
            assertThatThrownBy(() -> new RequestLogFilter().doFilter(request, response, (req, res) -> {
                        assertThat(MDC.get("route")).isEqualTo("UNMAPPED");
                        MDC.put("route", "/v1/orgs/{orgId}");
                        MDC.put("orgId", "019414a0-2a7f-7c11-b7e8-0a6febdacefd");
                        response.setStatus(500);
                        throw new ServletException();
                    }))
                    .isInstanceOf(ServletException.class);
            assertThat(MDC.get("route")).isNull();
            assertThat(MDC.get("orgId")).isNull();
            assertThat(MDC.get("traceId")).isEqualTo("4bf92f3577b34da6a3ce929d0e0e4736");
        }
    }
}
