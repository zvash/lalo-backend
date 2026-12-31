package comms.shared.internal.logging;

import comms.shared.internal.web.RequestKeys;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;
import org.slf4j.MDC;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.HandlerMapping;

final class MdcInterceptor implements HandlerInterceptor {
    private static final Pattern UUID = Pattern.compile("(?i)[0-9a-f]{8}-(?:[0-9a-f]{4}-){3}[0-9a-f]{12}");

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        var userId = RequestKeys.authenticatedUserId(request.getUserPrincipal());
        if (userId != null) {
            MDC.put("userId", userId.value().toString());
        }
        if (handler instanceof HandlerMethod
                && request.getAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE) instanceof String route) {
            MDC.put("route", route);
            if (request.getAttribute(HandlerMapping.URI_TEMPLATE_VARIABLES_ATTRIBUTE) instanceof Map<?, ?> variables) {
                for (String key : java.util.List.of("orgId", "workspaceId")) {
                    if (variables.get(key) instanceof String id
                            && UUID.matcher(id).matches()) {
                        MDC.put(key, id.toLowerCase(Locale.ROOT));
                    }
                }
            }
        }
        return true;
    }
}
