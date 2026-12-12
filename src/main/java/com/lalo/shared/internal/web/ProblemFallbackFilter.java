package com.lalo.shared.internal.web;

import com.lalo.shared.ApiException;
import jakarta.servlet.DispatcherType;
import jakarta.servlet.FilterChain;
import jakarta.servlet.RequestDispatcher;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpFilter;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.web.servlet.HandlerExceptionResolver;

final class ProblemFallbackFilter extends HttpFilter {
    private final HandlerExceptionResolver resolver;
    private final ProblemFactory problems;
    private final TraceIds traceIds;

    ProblemFallbackFilter(HandlerExceptionResolver resolver, ProblemFactory problems, TraceIds traceIds) {
        this.resolver = resolver;
        this.problems = problems;
        this.traceIds = traceIds;
    }

    @Override
    protected void doFilter(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws IOException, ServletException {
        if (request.getDispatcherType() == DispatcherType.ERROR) {
            var status = (Integer) request.getAttribute(RequestDispatcher.ERROR_STATUS_CODE);
            problems.write(
                    request, response, new ApiException(ProblemDetailsAdvice.forStatus(status == null ? 500 : status)));
            return;
        }
        traceIds.forRequest(request);
        try {
            chain.doFilter(request, response);
        } catch (Exception failure) {
            if (!response.isCommitted() && resolver.resolveException(request, response, null, failure) == null) {
                throw failure;
            }
        }
    }
}
