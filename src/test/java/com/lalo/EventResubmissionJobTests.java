package com.lalo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import java.io.IOException;
import java.time.Duration;
import java.time.LocalDateTime;
import net.javacrumbs.shedlock.core.LockAssert;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.ConfigurationPropertySources;
import org.springframework.boot.env.YamlPropertySourceLoader;
import org.springframework.core.io.ClassPathResource;
import org.springframework.modulith.events.FailedEventPublications;
import org.springframework.modulith.events.ResubmissionOptions;
import org.springframework.scheduling.support.CronExpression;

class EventResubmissionJobTests {
    @Test
    @DisplayName("TRD 6.5: the job resubmits with a minimum age of 1 minute and a batch size of 500")
    void passesTheTrdOptions() throws IOException {
        var failed = mock(FailedEventPublications.class);
        var job = new EventResubmissionJob(failed, productionProperties());
        LockAssert.TestHelper.makeAllAssertsPass(true);
        try {
            job.resubmitFailedPublications();
        } finally {
            LockAssert.TestHelper.makeAllAssertsPass(false);
        }
        var options = ArgumentCaptor.forClass(ResubmissionOptions.class);
        verify(failed).resubmit(options.capture());
        assertThat(options.getValue().getMinAge()).isEqualTo(Duration.ofMinutes(1));
        assertThat(options.getValue().getBatchSize()).isEqualTo(500);
        assertThat(options.getValue().getMaxInFlight()).isEqualTo(500);
    }

    @Test
    void refusesToRunWithoutTheLock() throws IOException {
        var job = new EventResubmissionJob(mock(FailedEventPublications.class), productionProperties());
        assertThatThrownBy(job::resubmitFailedPublications).isInstanceOf(IllegalStateException.class);
    }

    @Test
    @DisplayName("TRD 6.5: application.yaml runs the job every minute")
    void productionCronRunsEveryMinute() throws IOException {
        var cron = CronExpression.parse(productionProperties().cron());
        var t = LocalDateTime.of(2026, 12, 13, 10, 0, 30);
        assertThat(cron.next(t)).isEqualTo(t.withMinute(1).withSecond(0));
        assertThat(cron.next(t.withMinute(1).withSecond(0)))
                .isEqualTo(t.withMinute(2).withSecond(0));
    }

    @Test
    void productionLeaseCoversDispatch() throws IOException {
        var properties = productionProperties();
        assertThat(properties.lockAtMostFor()).isEqualTo(Duration.ofMinutes(2));
        assertThat(properties.lockAtLeastFor()).isEqualTo(Duration.ofSeconds(20));
    }

    @ParameterizedTest
    @CsvSource({
        "invalid, 60, 500, 500, 120, 20",
        "-, -1, 500, 500, 120, 20",
        "-, 60, 0, 500, 120, 20",
        "-, 60, 500, 0, 120, 20",
        "-, 60, 500, 500, 0, 0",
        "-, 60, 500, 500, 120, -1",
        "-, 60, 500, 500, 120, 121"
    })
    void rejectsInvalidSettings(String cron, int age, int batch, int inFlight, int maximum, int minimum) {
        assertThatThrownBy(() -> new EventResubmissionProperties(
                        cron,
                        Duration.ofSeconds(age),
                        batch,
                        inFlight,
                        Duration.ofSeconds(maximum),
                        Duration.ofSeconds(minimum)))
                .isInstanceOf(IllegalArgumentException.class);
    }

    private static EventResubmissionProperties productionProperties() throws IOException {
        var sources = new YamlPropertySourceLoader().load("production", new ClassPathResource("application.yaml"));
        return new Binder(ConfigurationPropertySources.from(sources))
                .bind("lalo.events.resubmission", EventResubmissionProperties.class)
                .get();
    }
}
