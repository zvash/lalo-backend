package comms.organizations;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.*;
import java.util.regex.Pattern;

class LockOwnershipTests {
    @org.junit.jupiter.api.Test
    void onlyLockClassesTakeRowLocks() throws java.io.IOException {
        var rowLock = Pattern.compile("(?i)" + "for" + "\\s+(?:(?:no\\s+)?key\\s+)?(?:update|share)\\b");
        try (var files = Files.walk(Path.of("src/main/java/comms/organizations"))) {
            for (var p : files.filter(p -> p.toString().endsWith(".java")).toList()) {
                if (rowLock.matcher(Files.readString(p)).find())
                    assertThat(p.getFileName().toString()).isIn("OrganizationLock.java", "WorkspaceLock.java");
            }
        }
    }
}
