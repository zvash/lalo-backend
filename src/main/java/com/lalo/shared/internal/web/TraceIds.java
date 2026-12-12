package com.lalo.shared.internal.web;

import io.micrometer.tracing.Tracer;
import java.util.UUID;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Component;

@Component
final class TraceIds {

    private final ObjectProvider<Tracer> tracer;

    TraceIds(ObjectProvider<Tracer> tracer) {
        this.tracer = tracer;
    }

    String current() {
        var span = tracer.getIfAvailable(() -> Tracer.NOOP).currentSpan();
        // Micrometer's no-op tracer returns a span with an empty trace ID.
        var traceId = span == null ? "" : span.context().traceId();
        return traceId.isEmpty() ? UUID.randomUUID().toString().replace("-", "") : traceId;
    }
}
