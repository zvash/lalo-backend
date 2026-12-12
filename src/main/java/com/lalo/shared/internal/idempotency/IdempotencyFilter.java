package com.lalo.shared.internal.idempotency;

import com.lalo.shared.CommonErrorCode;
import com.lalo.shared.Idempotent;
import com.lalo.shared.internal.idempotency.Reservation.Done;
import com.lalo.shared.internal.idempotency.Reservation.Reserved;
import com.lalo.shared.internal.web.LimitedBodyRequest;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.jspecify.annotations.Nullable;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.util.ContentCachingResponseWrapper;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;

final class IdempotencyFilter extends OncePerRequestFilter {
    static final String RESERVATION = Reserved.class.getName();
    private final IdempotencyStore store;
    private final ObjectMapper mapper;

    IdempotencyFilter(IdempotencyStore store, ObjectMapper mapper) {
        this.store = store;
        this.mapper = mapper;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !"POST".equals(request.getMethod()) || request.getHeader(Idempotent.HEADER) == null;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        var buffered = LimitedBodyRequest.buffer(request);
        var captured = new ContentCachingResponseWrapper(response);
        boolean completed = false;
        try {
            chain.doFilter(buffered, captured);
            completed = true;
        } finally {
            if (request.getAttribute(RESERVATION) instanceof Reserved reserved) {
                store.finish(reserved, completed ? result(reserved, captured) : null);
            }
            // Let the outer problem filter replace a partial response if the chain threw.
            if (completed) {
                captured.copyBodyToResponse();
            }
        }
    }

    private @Nullable Done result(Reserved reserved, ContentCachingResponseWrapper response) {
        int status = response.getStatus();
        if (status != 400 && (status < 200 || status >= 300)) {
            return null;
        }
        byte[] body = response.getContentAsByteArray();
        if (status == 400) {
            if (!MediaType.APPLICATION_PROBLEM_JSON_VALUE.equals(response.getContentType())
                    || !(mapper.readTree(body) instanceof ObjectNode problem)
                    || !CommonErrorCode.VALIDATION_FAILED
                            .code()
                            .equals(problem.path("code").asString(""))) {
                return null;
            }
            problem.remove("traceId");
            body = mapper.writeValueAsBytes(problem);
        }
        return new Done(
                reserved.fingerprint(),
                status,
                response.getContentType(),
                response.getHeader(HttpHeaders.LOCATION),
                body);
    }
}
