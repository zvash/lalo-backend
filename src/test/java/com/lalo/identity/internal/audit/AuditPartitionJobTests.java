package com.lalo.identity.internal.audit;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.lalo.identity.internal.store.AuditPartitions;
import java.time.*;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.scheduling.annotation.Scheduled;

class AuditPartitionJobTests {
    @Test
    void locked() throws Exception {
        var method = AuditPartitionJob.class.getMethod("maintain");
        var lock = method.getAnnotation(SchedulerLock.class);
        assertThat(lock.name()).isEqualTo("security-audit-partitions");
        assertThat(lock.lockAtMostFor()).isEqualTo("${lalo.audit.partitions.lock-at-most-for}");
        assertThat(lock.lockAtLeastFor()).isEqualTo("${lalo.audit.partitions.lock-at-least-for}");
        assertThat(method.getAnnotation(Scheduled.class).zone()).isEqualTo("UTC");
        assertThatThrownBy(() -> new AuditPartitionJob(mock(AuditPartitions.class)).maintain())
                .isInstanceOf(IllegalStateException.class);
    }

    @Test
    void cachesAndReportsFailure() {
        var store = mock(AuditPartitions.class);
        var clock = mock(Clock.class);
        var now = Instant.now();
        when(clock.instant()).thenReturn(now, now.plusSeconds(599), now.plusSeconds(600));
        when(store.ahead()).thenReturn(3).thenThrow(new DataAccessResourceFailureException("private"));
        var metrics = new AuditPartitionMetrics(
                store,
                new AuditPartitionProperties(Duration.ofMinutes(5), Duration.ZERO, Duration.ofMinutes(10)),
                clock);
        assertThat(metrics.current()).isEqualTo(3);
        assertThat(metrics.current()).isEqualTo(3);
        assertThat(metrics.current()).isNaN();
    }
}
