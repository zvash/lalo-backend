package smoke;

import org.junit.jupiter.api.*;

class M1Smoke {
    @Test
    @DisplayName("F1 F2 F3 F4 F5 F6 F7 ID-01 ID-02 ID-03 ID-05 USR-01 ORG-01 ORG-03 ORG-05 ORG-06")
    void freshAccounts() {
        try (var checks = new SmokeChecks(SmokeTarget.from(System.getenv()), System.out::println)) {
            checks.run();
        }
    }
}
