package com.lalo;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.aop.support.AopUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Import;
import org.springframework.modulith.events.AbandonPolicy;
import org.springframework.modulith.events.EventPublication.Status;
import org.springframework.modulith.events.config.StalenessProperties;
import org.springframework.modulith.events.core.EventPublicationRepository;
import org.springframework.modulith.events.jdbc.JdbcRepositorySettings;
import org.springframework.modulith.events.support.CompletionRegisteringBeanPostProcessor;
import org.springframework.scheduling.annotation.SchedulingConfigurer;
import org.springframework.scheduling.config.ScheduledTaskRegistrar;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

@SpringBootTest
@Import(PostgresTestConfiguration.class)
class EventPublicationSettingsIT {

    @MockitoBean
    JwtDecoder jwtDecoder;

    @Autowired
    ApplicationContext context;

    @Autowired
    JdbcRepositorySettings jdbcSettings;

    @Autowired
    StalenessProperties staleness;

    @Test
    @DisplayName("TRD 6.5: every event publication setting is applied")
    void appliesTheTrdSettings() {
        assertThat(jdbcSettings.getSchema()).isEqualTo("modulith");
        assertThat(jdbcSettings.isDeleteCompletion()).isTrue();

        var environment = context.getEnvironment();
        assertThat(environment.getProperty("spring.modulith.events.completion")).isEqualTo("in-listener");
        assertThat(context.getBeansOfType(CompletionRegisteringBeanPostProcessor.class))
                .hasSize(1);
        assertThat(environment.getProperty("spring.modulith.events.jdbc.use-legacy-structure", Boolean.class))
                .isFalse();
        assertThat(AopUtils.getTargetClass(context.getBean(EventPublicationRepository.class))
                        .getSimpleName())
                .isEqualTo("JdbcEventPublicationRepositoryV2");
        assertThat(environment.getProperty("spring.modulith.events.staleness.check-interval"))
                .isEqualTo("1m");

        assertThat(context.containsBean("databaseSchemaInitializer")).isFalse();
        assertThat(environment.getProperty(
                        "spring.modulith.events.republish-outstanding-events-on-restart", Boolean.class))
                .isFalse();
        for (var status : List.of(Status.PUBLISHED, Status.PROCESSING, Status.RESUBMITTED)) {
            assertThat(staleness.getStaleness(status)).isEqualTo(Duration.ofMinutes(5));
        }
        assertThat(context.getBeansOfType(AbandonPolicy.class)).isEmpty();
        assertThat(environment.containsProperty("spring.modulith.events.resubmission.abandon-after-attempts"))
                .isFalse();
    }

    @Test
    void monitorChecksEveryMinute() {
        var tasks = new ScheduledTaskRegistrar();
        context.getBeansOfType(SchedulingConfigurer.class).values().stream()
                .filter(configurer -> configurer.getClass().getSimpleName().equals("StalenessMonitorConfiguration"))
                .forEach(configurer -> configurer.configureTasks(tasks));
        assertThat(tasks.getFixedDelayTaskList())
                .singleElement()
                .satisfies(task -> assertThat(task.getIntervalDuration()).isEqualTo(Duration.ofMinutes(1)));
    }
}
