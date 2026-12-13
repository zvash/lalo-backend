package fixture;

import org.junit.jupiter.api.extension.AfterAllCallback;
import org.junit.jupiter.api.extension.BeforeAllCallback;
import org.junit.jupiter.api.extension.ExtensionContext;
import org.springframework.boot.logging.LoggingSystem;

// Boot initializes Logback and its console format once per JVM, even for different Spring test contexts.
public class FreshLogging implements BeforeAllCallback, AfterAllCallback {
    private static final String FORMAT = "CONSOLE_LOG_STRUCTURED_FORMAT";
    private String previous;

    @Override
    public void beforeAll(ExtensionContext context) {
        previous = System.clearProperty(FORMAT);
        LoggingSystem.get(getClass().getClassLoader()).cleanUp();
    }

    @Override
    public void afterAll(ExtensionContext context) {
        if (previous == null) {
            System.clearProperty(FORMAT);
        } else {
            System.setProperty(FORMAT, previous);
        }
    }
}
