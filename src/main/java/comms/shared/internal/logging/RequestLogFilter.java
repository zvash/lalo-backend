package comms.shared.internal.logging;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.servlet.HandlerMapping;

final class RequestLogFilter extends OncePerRequestFilter {
    private static final Logger log = LoggerFactory.getLogger(RequestLogFilter.class);
    private static final Set<String> METHODS =
            Set.of("GET", "HEAD", "POST", "PUT", "PATCH", "DELETE", "OPTIONS", "TRACE", "CONNECT");

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        long start = System.nanoTime();
        MDC.put("route", "UNMAPPED");
        MDC.remove("orgId");
        MDC.remove("workspaceId");
        MDC.remove("userId");
        try {
            chain.doFilter(request, response);
        } finally {
            try {
                String method = request.getMethod();
                if ("UNMAPPED".equals(MDC.get("route"))
                        && request.getAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE) instanceof String route
                        && "/v1/realtime".equals(route)) {
                    MDC.put("route", route);
                }
                log.atInfo()
                        .addKeyValue("method", METHODS.contains(method) ? method : "OTHER")
                        .addKeyValue("status", response.getStatus())
                        .addKeyValue("durationMs", TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start))
                        .log("Request completed");
            } finally {
                // The enclosing observation filter owns traceId and spanId.
                MDC.remove("route");
                MDC.remove("orgId");
                MDC.remove("workspaceId");
                MDC.remove("userId");
            }
        }
    }
}
