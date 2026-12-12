package com.lalo.shared.internal.idempotency;

import static com.lalo.shared.CommonErrorCode.IDEMPOTENCY_KEY_IN_USE;
import static com.lalo.shared.CommonErrorCode.IDEMPOTENCY_KEY_REUSED;

import com.lalo.shared.ApiException;
import com.lalo.shared.Idempotent;
import com.lalo.shared.internal.idempotency.Reservation.Done;
import com.lalo.shared.internal.idempotency.Reservation.Reserved;
import com.lalo.shared.internal.idempotency.Reservation.Running;
import com.lalo.shared.internal.idempotency.Reservation.Unavailable;
import com.lalo.shared.internal.web.LimitedBodyRequest;
import com.lalo.shared.internal.web.TraceIds;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.time.Duration;
import java.util.Map;
import java.util.Objects;
import org.springframework.beans.factory.BeanFactory;
import org.springframework.http.HttpHeaders;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.util.WebUtils;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;

final class IdempotencyInterceptor implements HandlerInterceptor {
    private final IdempotencyStore store;
    private final BeanFactory beans;
    private final ObjectMapper mapper;
    private final TraceIds traceIds;

    IdempotencyInterceptor(IdempotencyStore store, BeanFactory beans, ObjectMapper mapper, TraceIds traceIds) {
        this.store = store;
        this.beans = beans;
        this.mapper = mapper;
        this.traceIds = traceIds;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler)
            throws IOException {
        if (!"POST".equals(request.getMethod()) || !(handler instanceof HandlerMethod method)) {
            return true;
        }
        var policy = method.getMethodAnnotation(Idempotent.class);
        if (policy == null) {
            return true;
        }
        var key = IdempotencyKey.from(request);
        var buffered = Objects.requireNonNull(WebUtils.getNativeRequest(request, LimitedBodyRequest.class));
        var fingerprint = IdempotencyKey.fingerprint(request, buffered.body());
        return switch (store.reserve(key, fingerprint)) {
            case Reserved reserved -> {
                request.setAttribute(IdempotencyFilter.RESERVATION, reserved);
                yield true;
            }
            case Unavailable ignored -> true;
            case Running running
            when fingerprint.equals(running.fingerprint()) ->
                throw new ApiException(IDEMPOTENCY_KEY_IN_USE, null, Map.of(), Duration.ofSeconds(1));
            case Done done
            when fingerprint.equals(done.fingerprint()) -> {
                beans.getBean(policy.replayAccess()).check(request, done.status(), done.location(), done.body());
                replay(request, response, done);
                yield false;
            }
            case Running _, Done _ -> throw new ApiException(IDEMPOTENCY_KEY_REUSED);
        };
    }

    private void replay(HttpServletRequest request, HttpServletResponse response, Done done) throws IOException {
        var body = done.body();
        if (done.status() == 400) {
            var problem = (ObjectNode) mapper.readTree(body);
            problem.put("traceId", traceIds.forRequest(request));
            body = mapper.writeValueAsBytes(problem);
        }
        response.setStatus(done.status());
        response.setContentType(done.contentType());
        if (done.location() != null) {
            response.setHeader(HttpHeaders.LOCATION, done.location());
        }
        response.setHeader("Idempotent-Replayed", "true");
        response.getOutputStream().write(body);
    }
}
