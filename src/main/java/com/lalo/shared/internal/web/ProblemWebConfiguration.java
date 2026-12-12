package com.lalo.shared.internal.web;

import jakarta.servlet.DispatcherType;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.security.web.firewall.RequestRejectedHandler;
import org.springframework.web.servlet.HandlerExceptionResolver;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(ApiProperties.class)
class ProblemWebConfiguration {
    @Bean
    FilterRegistrationBean<ProblemFallbackFilter> problemFallbackFilter(
            @Qualifier("handlerExceptionResolver") HandlerExceptionResolver resolver,
            ProblemFactory problems,
            TraceIds traceIds) {
        var registration = new FilterRegistrationBean<>(new ProblemFallbackFilter(resolver, problems, traceIds));
        registration.setOrder(Ordered.HIGHEST_PRECEDENCE + 20);
        registration.setDispatcherTypes(DispatcherType.REQUEST, DispatcherType.ASYNC, DispatcherType.ERROR);
        return registration;
    }

    @Bean
    FilterRegistrationBean<RequestBodyLimitFilter> requestBodyLimitFilter(ApiProperties api) {
        var registration = new FilterRegistrationBean<>(new RequestBodyLimitFilter(api));
        registration.setOrder(Ordered.HIGHEST_PRECEDENCE + 30);
        registration.setDispatcherTypes(DispatcherType.REQUEST);
        return registration;
    }

    @Bean
    RequestRejectedHandler requestRejectedHandler(
            @Qualifier("handlerExceptionResolver") HandlerExceptionResolver resolver) {
        return (request, response, failure) -> {
            if (!response.isCommitted()) {
                resolver.resolveException(request, response, null, failure);
            }
        };
    }
}
