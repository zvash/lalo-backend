package comms.identity.events;

import static org.assertj.core.api.Assertions.assertThat;

import comms.identity.CurrentUser;
import comms.shared.UserId;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class AccountProvisionedTests {
    @Test
    void redactsProfileData() {
        var id = new UserId(UUID.randomUUID());
        var event = new AccountProvisioned(id, "private@test.com", "Secret", "fr");
        assertThat(event.toString()).isEqualTo("AccountProvisioned[userId=" + id.value() + "]");
        assertThat(new CurrentUser(id, event.email()).toString()).doesNotContain(event.email());
    }
}
