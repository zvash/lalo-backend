package comms.identity.internal.access;

import comms.identity.AccessPolicy;
import comms.identity.RequiresPermission;
import comms.shared.*;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.HandlerMapping;

final class PermissionInterceptor implements HandlerInterceptor {
    private static final Pattern UUID_TEXT = Pattern.compile("(?i)[0-9a-f]{8}-(?:[0-9a-f]{4}-){3}[0-9a-f]{12}");
    private final AccessPolicy policy;

    PermissionInterceptor(AccessPolicy policy) {
        this.policy = policy;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        if (!(handler instanceof HandlerMethod method)
                || !AnnotatedElementUtils.hasAnnotation(method.getBeanType(), Controller.class)) {
            return true;
        }
        var required = method.getMethodAnnotation(RequiresPermission.class);
        if (!(request.getAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE) instanceof String route)
                || OrganizationRoute.violation(route, required != null).isPresent())
            throw new IllegalStateException("Invalid handler mapping");
        if (required == null) return true;
        policy.check(callerOf(request), orgIdOf(request), required.value());
        return true;
    }

    private static OrgId orgIdOf(HttpServletRequest request) {

        var variables = request.getAttribute(HandlerMapping.URI_TEMPLATE_VARIABLES_ATTRIBUTE);
        String key = variables instanceof Map<?, ?> vars && vars.containsKey("workspaceId") ? "workspaceId" : "orgId";
        String text = variables instanceof Map<?, ?> map ? (String) map.get(key) : null;
        if (text == null) throw new IllegalStateException("Missing organization variable");
        if (!UUID_TEXT.matcher(text).matches()) {
            throw ApiException.validation(
                    List.of(new FieldViolation(key, "INVALID_FORMAT", "Use the correct format.")));
        }
        return new OrgId(UUID.fromString(text));
    }

    private static UserId callerOf(HttpServletRequest request) {
        if (request.getUserPrincipal() instanceof UserPrincipal user
                && user instanceof Authentication auth
                && auth.isAuthenticated()
                && user.userId() != null) {
            return user.userId();
        }
        throw new ApiException(CommonErrorCode.UNAUTHENTICATED);
    }
}
