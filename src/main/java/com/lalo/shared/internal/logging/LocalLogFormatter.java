package com.lalo.shared.internal.logging;

import static com.lalo.shared.internal.logging.LogMaskingCustomizer.REQUEST_FIELDS;

import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.classic.spi.ThrowableProxy;
import org.springframework.boot.logging.StackTracePrinter;
import org.springframework.boot.logging.structured.StructuredLogFormatter;

/** Plain text for local development, using the same field restrictions and exception printer as JSON. */
public final class LocalLogFormatter implements StructuredLogFormatter<ILoggingEvent> {
    private final StackTracePrinter printer;

    public LocalLogFormatter(StackTracePrinter printer) {
        this.printer = printer;
    }

    @Override
    public String format(ILoggingEvent event) {
        var line = new StringBuilder()
                .append(event.getInstant())
                .append(' ')
                .append(event.getLevel())
                .append(' ')
                .append(event.getLoggerName())
                .append(" - ")
                .append(event.getFormattedMessage());
        event.getMDCPropertyMap().forEach((key, value) -> appendField(line, key, value));
        if (event.getKeyValuePairs() != null) {
            event.getKeyValuePairs().forEach(pair -> appendField(line, pair.key, pair.value));
        }
        if (event.getThrowableProxy() instanceof ThrowableProxy proxy) {
            line.append('\n').append(printer.printStackTraceToString(proxy.getThrowable()));
        }
        return SensitiveDataMasker.mask(line.toString()) + System.lineSeparator();
    }

    private static void appendField(StringBuilder line, String key, Object value) {
        if (REQUEST_FIELDS.contains(key)) {
            line.append(' ').append(key).append('=').append(value);
        }
    }
}
