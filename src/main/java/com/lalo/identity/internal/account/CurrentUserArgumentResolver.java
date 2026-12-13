package com.lalo.identity.internal.account;

import com.lalo.identity.CurrentUser;
import com.lalo.shared.ApiException;
import com.lalo.shared.CommonErrorCode;
import org.springframework.core.MethodParameter;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.bind.support.WebDataBinderFactory;
import org.springframework.web.context.request.NativeWebRequest;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.method.support.ModelAndViewContainer;

final class CurrentUserArgumentResolver implements HandlerMethodArgumentResolver {
    @Override
    public boolean supportsParameter(MethodParameter parameter) {
        return parameter.getParameterType() == CurrentUser.class;
    }

    @Override
    public CurrentUser resolveArgument(
            MethodParameter parameter,
            ModelAndViewContainer container,
            NativeWebRequest request,
            WebDataBinderFactory binder) {
        if (SecurityContextHolder.getContext().getAuthentication() instanceof LaloAuthentication auth
                && auth.isAuthenticated()) {
            return auth.currentUser();
        }
        throw new ApiException(CommonErrorCode.UNAUTHENTICATED);
    }
}
