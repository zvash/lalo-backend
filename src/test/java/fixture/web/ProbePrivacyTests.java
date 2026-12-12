package fixture.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ProbePrivacyTests {
    @Test
    void sensitiveDtosDoNotPrintUserText() {
        var id = UUID.randomUUID();
        var value = "Private-" + id;
        assertThat(new ProbeController.GroupRequest(value, List.of(id)).toString())
                .doesNotContain(value);
        assertThat(new ProbeController.GroupResponse(id, value, Instant.EPOCH).toString())
                .doesNotContain(value);
        assertThat(new ProbeController.MessageRequest(value).toString()).doesNotContain(value);
    }
}
