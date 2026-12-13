package com.lalo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

import fixture.events.EventProbe;
import fixture.events.EventProbeConfiguration;
import fixture.events.EventRows;
import fixture.events.EventRows.Row;
import fixture.events.ProbeEvent;
import fixture.events.ProbeListener;
import java.time.Duration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

@SpringBootTest
@Import({PostgresTestConfiguration.class, EventProbeConfiguration.class})
class EventPublicationRegistryIT {

    @MockitoBean
    JwtDecoder jwtDecoder;

    @Autowired
    EventProbe probe;

    @Autowired
    ProbeListener listener;

    @Autowired
    EventRows rows;

    @BeforeEach
    void reset() {
        rows.deleteFixtureRows();
        listener.reset();
    }

    @Test
    @DisplayName(
            "ADR-007: the publication is stored with the business transaction and deleted when the listener completes")
    void storesWithTheTransactionAndDeletesOnCompletion() {
        var event = ProbeEvent.failingTimes(0);
        listener.holdNextSuccess();
        try {
            probe.publish(event);
            await().untilAsserted(
                            () -> assertThat(rows.find(event)).map(Row::status).contains("PROCESSING"));
        } finally {
            listener.release();
        }
        await().untilAsserted(() -> assertThat(rows.find(event)).isEmpty()); // completion-mode delete
        assertThat(listener.attempts(event)).isOne();
        assertThat(listener.effects()).containsExactly(event.id());
    }

    @Test
    @DisplayName("ADR-007: a rolled-back transaction stores no publication and calls no listener")
    void rollbackStoresNothing() {
        var event = ProbeEvent.failingTimes(0);
        probe.publishAndRollBack(event);
        await().during(Duration.ofSeconds(1))
                .atMost(Duration.ofSeconds(2))
                .untilAsserted(() -> assertThat(listener.attempts(event)).isZero());
        assertThat(rows.find(event)).isEmpty();
    }

    @Test
    @DisplayName("TR-03: a failing listener leaves its publication FAILED after one attempt")
    void failureMarksFailed() {
        var event = ProbeEvent.failingTimes(1);
        probe.publish(event);
        await().untilAsserted(() -> assertThat(rows.find(event))
                .hasValueSatisfying(row ->
                        assertThat(row).extracting(Row::status, Row::attempts).containsExactly("FAILED", 1)));
    }
}
