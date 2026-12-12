package com.lalo.shared.internal.web;

import io.micrometer.tracing.Tracer;
import jakarta.servlet.http.HttpServletRequest;
import java.util.UUID;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

@Component
public final class TraceIds {
    private static final String REQUEST_TRACE_ID = TraceIds.class.getName() + ".traceId";

    private final ObjectProvider<Tracer> tracer;

    TraceIds(ObjectProvider<Tracer> tracer) {
        this.tracer = tracer;
    }

    // Tomcat can dispatch an error after the observation filter has closed the original span.
    public String forRequest(HttpServletRequest request) {
        if (request.getAttribute(REQUEST_TRACE_ID) instanceof String id) {
            return id;
        }
        var id = current();
        request.setAttribute(REQUEST_TRACE_ID, id);
        return id;
    }

    String current() {
        var span = tracer.getIfAvailable(() -> Tracer.NOOP).currentSpan();
        // Micrometer's no-op tracer returns a span with an empty trace ID.
        var traceId = span == null ? "" : span.context().traceId();
        return traceId.isEmpty() ? UUID.randomUUID().toString().replace("-", "") : traceId;
    }
}
