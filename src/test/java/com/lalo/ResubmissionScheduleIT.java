package com.lalo;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.scheduling.config.CronTask;
import org.springframework.scheduling.config.ScheduledTask;
import org.springframework.scheduling.config.ScheduledTaskHolder;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.testcontainers.postgresql.PostgreSQLContainer;

@SpringBootTest(properties = "lalo.events.resubmission.cron=0 * * * * *") // overrides the test file
@Import(ResubmissionScheduleIT.IsolatedPostgres.class)
@DirtiesContext // close this context so its live job cannot touch later tests
class ResubmissionScheduleIT {
    // Spring wraps scheduled methods for outcome tracking but keeps the fully qualified method name.
    static final String RETRY_METHOD = EventResubmissionJob.class.getName() + ".resubmitFailedPublications";

    @TestConfiguration(proxyBeanMethods = false)
    static class IsolatedPostgres extends PostgresTestConfiguration {
        @Bean
        @Override
        PostgreSQLContainer postgres() {
            return container();
        }
    }

    @MockitoBean
    JwtDecoder jwtDecoder;

    @Autowired
    ScheduledTaskHolder scheduledTasks;

    @Test
    @DisplayName("TRD 6.5: the resubmission job is scheduled every minute")
    void jobIsScheduledEveryMinute() {
        assertThat(scheduledTasks.getScheduledTasks())
                .map(ScheduledTask::getTask)
                .filteredOn(CronTask.class::isInstance)
                .filteredOn(task -> task.toString().equals(RETRY_METHOD))
                .map(task -> ((CronTask) task).getExpression())
                .containsExactly("0 * * * * *");
    }
}
