package com.lalo.shared.internal.logging;

import java.io.IOException;
import org.springframework.boot.logging.StackTracePrinter;

/** Never call Throwable.toString() or print a message, cause, suppressed exception or source path. */
public final class SafeStackTracePrinter implements StackTracePrinter {
    @Override
    public void printStackTrace(Throwable failure, Appendable out) throws IOException {
        out.append(failure.getClass().getName());
        var frames = failure.getStackTrace();
        for (int i = 0; i < Math.min(frames.length, 20); i++) {
            var frame = frames[i];
            out.append("\n\tat ").append(frame.getClassName()).append('.').append(frame.getMethodName());
            if (frame.getLineNumber() > 0) {
                out.append(':').append(Integer.toString(frame.getLineNumber()));
            }
        }
    }
}
