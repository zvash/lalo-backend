package com.lalo.shared.internal.web;

import static org.assertj.core.api.Assertions.assertThat;

import io.micrometer.tracing.Tracer;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.micrometer.tracing.autoconfigure.MicrometerTracingAutoConfiguration;
import org.springframework.boot.micrometer.tracing.opentelemetry.autoconfigure.OpenTelemetryTracingAutoConfiguration;
import org.springframework.boot.opentelemetry.autoconfigure.OpenTelemetrySdkAutoConfiguration;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

class TraceIdsTests {

    private final ApplicationContextRunner context = new ApplicationContextRunner().withBean(TraceIds.class);

    @Test
    void usesTheActiveOpenTelemetryTrace() {
        context.withInitializer(new ConfigDataApplicationContextInitializer())
                .withConfiguration(AutoConfigurations.of(
                        OpenTelemetrySdkAutoConfiguration.class,
                        OpenTelemetryTracingAutoConfiguration.class,
                        MicrometerTracingAutoConfiguration.class))
                .run(ctx -> {
                    var ids = ctx.getBean(TraceIds.class);
                    var tracer = ctx.getBean(Tracer.class);
                    assertThat(ids.current()).matches("[0-9a-f]{32}");
                    var span = tracer.startScopedSpan("request");
                    try {
                        assertThat(span.context().sampled()).isTrue();
                        assertThat(ids.current())
                                .isEqualTo(span.context().traceId())
                                .matches("[0-9a-f]{32}");
                    } finally {
                        span.end();
                    }
                });
    }

    @Test
    void generatesFreshIdsWithoutATracer() {
        context.run(ctx -> {
            var ids = ctx.getBean(TraceIds.class);
            assertThat(ids.current()).matches("[0-9a-f]{32}").isNotEqualTo(ids.current());
        });
    }

    @Test
    void generatesAnIdForTheNoopTracer() {
        context.withBean(Tracer.class, () -> Tracer.NOOP)
                .run(ctx -> assertThat(ctx.getBean(TraceIds.class).current()).matches("[0-9a-f]{32}"));
    }
}
