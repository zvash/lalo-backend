package com.lalo.shared.internal.web;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.web.filter.OncePerRequestFilter;

/** Enforce the limit before authentication, even when no handler will read the body. */
final class RequestBodyLimitFilter extends OncePerRequestFilter {
    private final int maxBytes;

    RequestBodyLimitFilter(ApiProperties api) {
        maxBytes = Math.toIntExact(api.maxRequestBody().toBytes());
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        long length = request.getContentLengthLong();
        if (length > maxBytes) {
            throw new PayloadTooLargeException();
        }
        // The servlet container already bounds fixed-length streams to the declared length.
        chain.doFilter(length < 0 ? new LimitedBodyRequest(request, maxBytes) : request, response);
    }
}
