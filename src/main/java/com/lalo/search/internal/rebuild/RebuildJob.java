package com.lalo.search.internal.rebuild;

import com.lalo.search.internal.index.IndexKind;
import com.lalo.search.internal.index.IndexState;
import com.lalo.search.internal.index.RebuildStatus;
import com.lalo.search.internal.index.SearchUnavailableException;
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

/** TRD 11.4. Picks up requested rebuilds and continues interrupted ones after the last finished organization.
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
            @Value("${lalo.search.rebuild.lock-at-most-for}") Duration lease) {
        this.lifecycle = lifecycle;
        this.reindexer = reindexer;
        this.lease = lease;
    }

    @Scheduled(cron = "${lalo.search.rebuild.cron}")
    @SchedulerLock(name = LOCK_NAME, lockAtMostFor = "${lalo.search.rebuild.lock-at-most-for}", lockAtLeastFor = "0s")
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
            reindexer.organizations(state.cursor(), org -> {
                if (kind == IndexKind.MEMBERS) reindexer.members(org, target, this::keepLock);
                else reindexer.messages(org, null, null, target, this::keepLock);
                keepLock();
                progress.set(lifecycle.advance(progress.get(), org));
            });
            keepLock();
            lifecycle.finish(progress.get());
            log.info("Search index {} now uses version {}", kind.key(), state.nextVersion());
        } catch (SearchUnavailableException | DataAccessException | LockExtender.LockExtensionException unavailable) {
            // Keep RUNNING. The next tick, here or on another instance, continues after the last organization.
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
