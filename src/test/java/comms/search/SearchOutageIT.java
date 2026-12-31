package comms.search;

import static comms.identity.spi.MembershipStatus.ACTIVE;
import static comms.identity.spi.OrganizationRole.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import comms.IsolatedPostgresTestConfiguration;
import comms.ValkeyTestConfiguration;
import fixture.FreshLogging;
import fixture.chat.ChatRequests;
import fixture.events.EventRows;
import fixture.identity.AccessProbeConfiguration;
import fixture.organizations.MembershipRows;
import fixture.web.ProbeConfiguration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.test.annotation.DirtiesContext;
import tools.jackson.databind.json.JsonMapper;

@ExtendWith({FreshLogging.class, OutputCaptureExtension.class})
@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"comms.search.indexing.enabled=true", "comms.events.resubmission.cron=-"})
@Import({
    IsolatedPostgresTestConfiguration.class,
    ValkeyTestConfiguration.class,
    ProbeConfiguration.class,
    AccessProbeConfiguration.class,
    EventRows.class
})
@DirtiesContext
class SearchOutageIT {
    @Test
    @DisplayName("TRD 6.5, 12.8: without OpenSearch the backend starts, Chat works, events wait and no text is logged")
    void chatWorksAndEventsWait(
            CapturedOutput output,
            @LocalServerPort int port,
            @Autowired MembershipRows rows,
            @Autowired EventRows events) {
        for (String logger : List.of("org.apache.hc.client5.http.wire", "org.apache.hc.client5.http.headers"))
            assertThat(LoggerFactory.getLogger(logger).isDebugEnabled()).isFalse();
        var a = new ChatRequests(port);
        var b = new ChatRequests(port);
        rows.put(a.workspace, a.user, OWNER, ACTIVE);
        rows.put(a.workspace, b.user, MEMBER, ACTIVE);
        var path = "/v1/workspaces/" + a.workspace.value() + "/search/";
        assertThat(a.get(path + "messages?q=from:unknown").getStatusCode().value())
                .isEqualTo(200);
        var dm = new JsonMapper()
                .readTree(a.direct(a.workspace, b.user).getBody())
                .get("id")
                .asString();
        for (var kind : List.of("members", "messages")) {
            var failure = a.get(path + kind + "?q=test");
            assertThat(failure.getStatusCode().value()).isEqualTo(503);
            assertThat(failure.getHeaders().getFirst("Retry-After")).isNotBlank();
            assertThat(new JsonMapper().readTree(failure.getBody()).path("code").asString())
                    .isEqualTo("SEARCH_UNAVAILABLE");
        }
        var text = "Canary outage text";
        var sent = a.send(a.workspace, UUID.fromString(dm), Map.of("clientMessageId", UUID.randomUUID(), "text", text));
        assertThat(sent.getStatusCode().value()).isEqualTo(201);
        await().untilAsserted(() -> assertThat(events.countWithStatus("search.message-posted", "FAILED"))
                .isOne());
        assertThat(events.count("realtime.message-posted")).isZero();
        assertThat(output.getAll())
                .contains("Search indexes are not ready", "SearchUnavailableException")
                .doesNotContain(text);
    }
}
