package comms.search.internal.rebuild;

import comms.search.internal.index.IndexKind;
import comms.search.internal.index.IndexState;
import comms.search.internal.index.RebuildStatus;
import comms.search.internal.index.SearchUnavailableException;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import net.javacrumbs.shedlock.core.LockAssert;
import net.javacrumbs.shedlock.core.LockExtender;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataAccessException;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** TRD 11.4. Picks up requested rebuilds and continues interrupted ones after the last finished workspace.
 *  A cron trigger hands each run to its own thread. A fixed delay would block the shared scheduler thread. */
@Component
public class RebuildJob {
    static final String LOCK_NAME = "search-rebuild";
    private static final Logger log = LoggerFactory.getLogger(RebuildJob.class);

    private final IndexLifecycle lifecycle;
    private final OrganizationReindexer reindexer;
    private final Duration lease;

    RebuildJob(
            IndexLifecycle lifecycle,
            OrganizationReindexer reindexer,
            @Value("${comms.search.rebuild.lock-at-most-for}") Duration lease) {
        this.lifecycle = lifecycle;
        this.reindexer = reindexer;
        this.lease = lease;
    }

    @Scheduled(cron = "${comms.search.rebuild.cron}")
    @SchedulerLock(name = LOCK_NAME, lockAtMostFor = "${comms.search.rebuild.lock-at-most-for}", lockAtLeastFor = "0s")
    public void run() {
        LockAssert.assertLocked();
        for (var state : lifecycle.all()) if (state.status() == RebuildStatus.RUNNING) rebuild(state);
    }

    private void rebuild(IndexState state) {
        var kind = state.kind();
        var progress = new AtomicReference<>(state);
        try {
            // Live listeners write to both versions, so this copy goes to the new one only.
            var target = List.of(state.nextVersion());
            reindexer.organizations(state.cursor(), workspace -> {
                if (kind == IndexKind.MEMBERS) reindexer.members(workspace, target, this::keepLock);
                else reindexer.messages(workspace, null, null, target, this::keepLock);
                keepLock();
                progress.set(lifecycle.advance(progress.get(), workspace));
            });
            keepLock();
            lifecycle.finish(progress.get());
            log.info("Search index {} now uses version {}", kind.key(), state.nextVersion());
        } catch (SearchUnavailableException | DataAccessException | LockExtender.LockExtensionException unavailable) {
            // Keep RUNNING. The next tick, here or on another instance, continues after the last workspace.
            log.warn(
                    "Search rebuild of {} waits: {}",
                    kind.key(),
                    unavailable.getClass().getSimpleName());
        } catch (RuntimeException failure) {
            lifecycle.fail(progress.get());
            log.error(
                    "Search rebuild of {} failed ({})",
                    kind.key(),
                    failure.getClass().getSimpleName());
        }
    }

    private void keepLock() {
        LockExtender.extendActiveLock(lease, Duration.ZERO);
    }
}
