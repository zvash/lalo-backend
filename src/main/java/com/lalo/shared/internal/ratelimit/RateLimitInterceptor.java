package com.lalo.shared.internal.ratelimit;

import com.lalo.shared.RateLimited;
import com.lalo.shared.RateLimiter;
import com.lalo.shared.internal.web.RequestKeys;
import com.lalo.shared.internal.web.ValidationErrors;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.Map;
import java.util.UUID;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.HandlerMapping;

record RateLimitInterceptor(RateLimitProperties settings, RateLimiter limiter) implements HandlerInterceptor {
    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        if (!settings.enabled() || !(handler instanceof HandlerMethod method)) {
            return true;
        }
        var limit = method.getMethodAnnotation(RateLimited.class);
        if (limit != null) {
            var subject =
                    switch (settings.requirePolicy(limit.value()).key()) {
                        case USER -> RateLimiter.userSubject(request.getUserPrincipal());
                        case IP -> RequestKeys.digest(new byte[0], request.getRemoteAddr());
                        case ORG -> organization(request);
                    };
            limiter.consume(limit.value(), subject, 1);
        }
        return true;
    }

    private static String organization(HttpServletRequest request) {
        if (request.getAttribute(HandlerMapping.URI_TEMPLATE_VARIABLES_ATTRIBUTE) instanceof Map<?, ?> path
                && path.get("orgId") instanceof String id) {
            try {
                return UUID.fromString(id).toString();
            } catch (IllegalArgumentException invalid) {
                throw ValidationErrors.invalid("orgId");
            }
        }
        throw ValidationErrors.missing("orgId");
    }
}
