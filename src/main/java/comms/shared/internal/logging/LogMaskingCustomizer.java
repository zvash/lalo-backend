package comms.shared.internal.logging;

import java.util.Set;
import org.springframework.boot.json.JsonWriter;
import org.springframework.boot.logging.structured.StructuredLoggingJsonMembersCustomizer;

public final class LogMaskingCustomizer implements StructuredLoggingJsonMembersCustomizer<Object> {
    private static final Set<String> LOGSTASH = Set.of(
            "@timestamp", "@version", "message", "logger_name", "thread_name", "level", "level_value", "stack_trace");
    static final Set<String> REQUEST_FIELDS =
            Set.of("traceId", "spanId", "route", "orgId", "workspaceId", "userId", "method", "status", "durationMs");

    @Override
    public void customize(JsonWriter.Members<Object> members) {
        // Logstash flattens MDC and SLF4J key/value pairs into the top-level object.
        members.applyingPathFilter(path -> !LOGSTASH.contains(path.name()) && !REQUEST_FIELDS.contains(path.name()));
        members.applyingValueProcessor(JsonWriter.ValueProcessor.of(String.class, SensitiveDataMasker::mask));
    }
}
