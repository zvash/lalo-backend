package comms.search.internal.rebuild;

import comms.chat.MessageExport;
import comms.search.internal.SearchProperties;
import comms.search.internal.index.DayTotal;
import comms.search.internal.index.IndexKind;
import comms.search.internal.index.IndexState;
import comms.search.internal.index.RebuildStatus;
import comms.search.internal.index.SearchIndex;
import comms.search.internal.index.SearchUnavailableException;
import comms.search.internal.store.IndexStateRepository;
import comms.shared.WorkspaceId;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.util.HashMap;
import java.util.Map;
import java.util.TreeSet;
import java.util.function.Consumer;
import net.javacrumbs.shedlock.core.LockAssert;
import net.javacrumbs.shedlock.core.LockExtender;
import net.javacrumbs.shedlock.spring.annotation.SchedulerLock;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/** TRD 11.4: repair what live indexing missed, one workspace at a time. */
@Component
public class ReconciliationJob {
    static final String LOCK_NAME = "search-reconciliation";
    private static final Logger log = LoggerFactory.getLogger(ReconciliationJob.class);

    private final IndexLifecycle lifecycle;
    private final OrganizationReindexer reindexer;
    private final IndexStateRepository states;
    private final SearchIndex index;
    private final MessageExport messages;
    private final MeterRegistry meters;
    private final Clock clock;
    private final SearchProperties.Reconciliation settings;
    private final Duration lease;

    ReconciliationJob(
            IndexLifecycle lifecycle,
            OrganizationReindexer reindexer,
            IndexStateRepository states,
            SearchIndex index,
            MessageExport messages,
            MeterRegistry meters,
            Clock clock,
            SearchProperties settings,
            @Value("${comms.search.reconciliation.lock-at-most-for}") Duration lease) {
        this.lifecycle = lifecycle;
        this.reindexer = reindexer;
        this.states = states;
        this.index = index;
        this.messages = messages;
        this.meters = meters;
        this.clock = clock;
        this.settings = settings.reconciliation();
        this.lease = lease;
    }

    @Scheduled(cron = "${comms.search.reconciliation.cron}", zone = "UTC")
    @SchedulerLock(
            name = LOCK_NAME,
            lockAtMostFor = "${comms.search.reconciliation.lock-at-most-for}",
            lockAtLeastFor = "0s")
    public void run() {
        LockAssert.assertLocked();
        try {
            for (var kind : IndexKind.values()) {
                lifecycle.ensure(kind);
                lifecycle.retire(kind);
                var state = states.find(kind);
                if (state.status() == RebuildStatus.RUNNING) continue; // The rebuild already copies everything.
                reindexer.organizations(null, eachOrganization(state));
            }
        } catch (SearchUnavailableException | LockExtender.LockExtensionException stopped) {
            log.warn("Search reconciliation stopped: {}", stopped.getClass().getSimpleName());
        }
    }

    private Consumer<WorkspaceId> eachOrganization(IndexState state) {
        return workspace -> {
            keepLock();
            try {
                if (state.kind() == IndexKind.MEMBERS) members(state, workspace);
                else messages(state, workspace);
            } catch (SearchUnavailableException | LockExtender.LockExtensionException unavailable) {
                throw unavailable; // The other organizations would fail too.
            } catch (RuntimeException failure) {
                // One workspace must not stop the others. The next night tries again.
                log.error(
                        "Search reconciliation of {} failed for {} ({})",
                        state.kind().key(),
                        workspace.value(),
                        failure.getClass().getSimpleName());
            }
        };
    }

    /** Members are few, so write all of them and remove documents that no longer have an active member. */
    private void members(IndexState state, WorkspaceId workspace) {
        var indexed = index.memberIds(state.currentVersion(), workspace);
        var active = reindexer.members(workspace, state.writeVersions(), this::keepLock);
        var missing = active.stream().filter(user -> !indexed.contains(user)).count();
        indexed.removeAll(active);
        // Read each of them again: a person can rejoin while this runs.
        for (var user : indexed) reindexer.member(workspace, user, state.writeVersions());
        repaired(IndexKind.MEMBERS, missing + indexed.size());
    }

    private void messages(IndexState state, WorkspaceId workspace) {
        var to = clock.instant().minus(settings.settle());
        var from = to.atZone(ZoneOffset.UTC).toLocalDate().minusDays(settings.days() - 1L);
        var start = from.atStartOfDay(ZoneOffset.UTC).toInstant();
        var stored = stored(workspace, start, to);
        var indexed = index.messagesByDay(state.currentVersion(), workspace, start, to);
        var days = new TreeSet<>(stored.keySet());
        days.addAll(indexed.keySet());
        days.removeIf(day -> stored.getOrDefault(day, NONE).equals(indexed.getOrDefault(day, NONE)));
        for (var day : days) {
            var begin = day.atStartOfDay(ZoneOffset.UTC).toInstant();
            var end = day.plusDays(1).atStartOfDay(ZoneOffset.UTC).toInstant();
            reindexer.messages(workspace, begin, end.isBefore(to) ? end : to, state.writeVersions(), this::keepLock);
        }
        repaired(IndexKind.MESSAGES, days.size());
    }

    private static final DayTotal NONE = new DayTotal(0, 0);

    private Map<LocalDate, DayTotal> stored(WorkspaceId workspace, Instant from, Instant to) {
        var days = new HashMap<LocalDate, DayTotal>();
        messages.countByDay(workspace, from, to)
                .forEach((day, count) -> days.put(day, new DayTotal(count.messages(), count.versions())));
        return days;
    }

    private void repaired(IndexKind kind, long count) {
        if (count == 0) return;
        meters.counter("comms.search.reconciled", "index", kind.key()).increment(count);
        log.info("Search reconciliation repaired {} entries in {}", count, kind.key());
    }

    private void keepLock() {
        LockExtender.extendActiveLock(lease, Duration.ZERO);
    }
}
