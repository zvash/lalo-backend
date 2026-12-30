package comms;

import io.micrometer.core.instrument.MeterRegistry;
import java.util.concurrent.Future;
import java.util.concurrent.RejectedExecutionException;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

@Configuration(proxyBeanMethods = false)
class ListenerExecutorConfiguration {
    private record TimedTask(Runnable delegate, long queued, io.micrometer.core.instrument.Timer timer)
            implements Runnable {
        public void run() {
            timer.record(System.nanoTime() - queued, java.util.concurrent.TimeUnit.NANOSECONDS);
            delegate.run();
        }
    }
    // Keep Boot's applicationTaskExecutor available for MVC and unrelated async work.
    @Bean(defaultCandidate = false)
    ThreadPoolTaskExecutor listenerExecutor(MeterRegistry meters, org.springframework.core.env.Environment env) {
        var rejected = meters.counter("comms.events.rejected");
        var executor = new ThreadPoolTaskExecutor();
        if (env.matchesProfiles("local") && env.getProperty("comms.load.timings", Boolean.class, false)) {
            var timer = meters.timer("comms.load.listener.wait");
            executor.setTaskDecorator(task -> new TimedTask(task, System.nanoTime(), timer));
        }
        executor.setThreadNamePrefix("comms-listener-");
        executor.setCorePoolSize(2);
        executor.setMaxPoolSize(2);
        executor.setQueueCapacity(500); // One full retry batch, without borrowing connections while queued.
        executor.setRejectedExecutionHandler((task, pool) -> {
            rejected.increment();
            // Spring submits void @Async methods as futures. Leave the durable publication for stale recovery
            // without throwing through the commit callback or interrupting the rest of a retry batch.
            if (task instanceof TimedTask timed) task = timed.delegate();
            if (task instanceof Future<?> future) {
                future.cancel(false);
            } else {
                throw new RejectedExecutionException("Listener executor unavailable");
            }
        });
        return executor;
    }
}
