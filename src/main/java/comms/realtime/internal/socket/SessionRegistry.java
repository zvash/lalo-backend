package comms.realtime.internal.socket;

import comms.identity.AccountStatus;
import comms.organizations.MemberDirectory;
import comms.realtime.internal.RealtimeProperties;
import comms.realtime.internal.envelope.Envelope;
import comms.realtime.internal.fanout.ChannelFrame;
import comms.realtime.internal.fanout.ChannelSubscriber;
import comms.realtime.internal.fanout.MembershipFrame;
import comms.shared.UserId;
import comms.shared.UuidV7;
import comms.shared.WorkspaceId;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Clock;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import org.springframework.stereotype.Component;
import org.springframework.web.socket.CloseStatus;
import org.springframework.web.socket.TextMessage;
import org.springframework.web.socket.WebSocketSession;
import tools.jackson.databind.ObjectMapper;

@Component
public final class SessionRegistry {
    private static final class LocalUser {
        final Set<RealtimeSession> sessions = new CopyOnWriteArraySet<>();

        // Identity tokens survive refreshes, but never a removal followed by a rejoin.
        final Map<WorkspaceId, Object> grants = new ConcurrentHashMap<>();
        // Keep newer point reads until a full snapshot supersedes them.
        final Map<WorkspaceId, Long> points = new HashMap<>();
        volatile long snapshot;
        volatile long account;
        volatile boolean revoked;
        volatile boolean admitted;

        boolean valid(long now) {
            return admitted && !revoked && now - snapshot < WINDOW && now - account < ACCOUNT;
        }

        Runnable unsubscribe = () -> {};
    }

    private final ConcurrentHashMap<UserId, LocalUser> users = new ConcurrentHashMap<>();
    private final Set<RealtimeSession> connected = ConcurrentHashMap.newKeySet();
    private static final long WINDOW = TimeUnit.SECONDS.toNanos(5);
    private static final long ACCOUNT = TimeUnit.MINUTES.toNanos(5);
    private final AccountStatus accounts;
    private final SessionSlots slots;
    private final ScheduledExecutorService watchdog =
            Executors.newSingleThreadScheduledExecutor(Thread.ofVirtual().factory());
    private final AtomicBoolean refreshing = new AtomicBoolean(), checking = new AtomicBoolean();
    private final Semaphore controls = new Semaphore(2);

    @jakarta.annotation.PostConstruct
    void startChecks() {
        watchdog.scheduleAtFixedRate(() -> tick(System.nanoTime()), 100, 100, TimeUnit.MILLISECONDS);
    }

    @jakarta.annotation.PreDestroy
    void stopChecks() {
        watchdog.shutdownNow();
    }

    private final ChannelSubscriber channels;
    private final MemberDirectory directory;
    private final Clock clock;
    private final UuidV7 ids;
    private final ObjectMapper json;
    private final MeterRegistry meters;
    private final Counter unavailable;
    private final AtomicInteger count;
    private final long lease;
    private final RealtimeProperties settings;
    private volatile boolean accepting;

    public void resume() {
        channels.resume();
        accepting = true;
    }

    public boolean accepting() {
        return accepting && channels.healthy();
    }

    public void ping() {
        connected.forEach(s -> s.ping(settings.missedPongs()));
        channels.probe();
    }

    private void interrupted() {
        connected.forEach(s -> Thread.startVirtualThread(() -> close(s, CloseCodes.RETRY)));
    }

    public void shutdown() {
        accepting = false;
        long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(2);
        for (var s : connected) {
            var data = Map.of("reconnectAfterMs", ThreadLocalRandom.current().nextInt(5001));
            s.finish(
                    new TextMessage(json.writeValueAsBytes(
                            new Envelope<>("server.shutdown", ids.generateId(), null, clock.instant(), data))),
                    CloseCodes.RESTART);
        }
        while (!connected.isEmpty() && System.nanoTime() - end < 0)
            java.util.concurrent.locks.LockSupport.parkNanos(1000000);
        connected.forEach(s -> Thread.startVirtualThread(() -> close(s, CloseCodes.RESTART)));
        channels.stop();
    }

    SessionRegistry(
            AccountStatus accounts,
            SessionSlots slots,
            ChannelSubscriber channels,
            MemberDirectory directory,
            Clock clock,
            UuidV7 ids,
            ObjectMapper json,
            MeterRegistry meters,
            RealtimeProperties settings) {
        this.settings = settings;
        this.accounts = accounts;
        channels.onGap(this::interrupted);
        this.slots = slots;
        this.channels = channels;
        this.directory = directory;
        this.clock = clock;
        this.ids = ids;
        this.json = json;
        this.meters = meters;
        unavailable = meters.counter("comms.realtime.unavailable");
        count = meters.gauge("comms.realtime.connections", new AtomicInteger());
        lease = settings.sessionSlotTtl().toNanos();
    }

    void open(WebSocketSession socket, UserId user) {
        var session = new RealtimeSession(socket, user, System.nanoTime() + lease, this);
        count.incrementAndGet();
        try {
            boolean claimed;
            // A transport failure during the claim must release only after the script returns.
            synchronized (session) {
                socket.getAttributes().put(RealtimeSession.class.getName(), session);
                claimed = slots.claim(session);
            }
            if (!claimed) {
                close(session, CloseCodes.FULL);
                return;
            }
            register(session, (Long) socket.getAttributes().get("accountChecked"));
        } catch (RuntimeException ignored) {
            unavailable.increment();
            close(session, CloseCodes.RETRY);
        }
    }

    private void register(RealtimeSession session, long checked) {
        var user = session.user;
        while (session.live()) {
            var local = users.computeIfAbsent(user, ignored -> new LocalUser());
            synchronized (local) {
                // A last close may have removed this entry while we waited.
                if (users.get(user) != local) continue;
                try {
                    if (local.sessions.isEmpty())
                        local.unsubscribe = channels.subscribe(
                                user, frame -> deliver(local, frame), change -> control(user, local, change));
                    long start = System.nanoTime();
                    var current = directory.activeWorkspaces(user);
                    var payload = new Envelope.Ready(
                            settings.pingInterval().toMillis(),
                            current.stream().map(WorkspaceId::value).sorted().toList());
                    var frame = new TextMessage(json.writeValueAsBytes(
                            new Envelope<>("session.ready", ids.generateId(), null, clock.instant(), payload)));
                    if (!session.live()) break;
                    long now = System.nanoTime();
                    if (now - start >= WINDOW || now - checked >= ACCOUNT || local.admitted && !local.valid(now)) break;
                    apply(local, start, current);
                    if (!local.admitted || checked - local.account > 0) local.account = checked;
                    local.admitted = true;
                    session.send(frame, null);
                    local.sessions.add(session);
                    connected.add(session);
                    session.start();
                    if (!accepting || !channels.available())
                        Thread.startVirtualThread(() -> close(session, CloseCodes.RETRY));
                    return;
                } finally {
                    removeIfEmpty(user, local);
                }
            }
        }
        close(session, CloseCodes.RETRY);
    }

    // Never acquire the registration lock here. Subscription confirmation uses this same dispatch thread.
    private void deliver(LocalUser local, ChannelFrame frame) {
        var generation = local.grants.get(frame.workspaceId());
        if (generation == null || !local.valid(System.nanoTime())) {
            meters.counter("comms.realtime.dropped", "reason", "organization").increment();
            return;
        }
        for (var session : local.sessions)
            session.enqueue(
                    frame.payload(),
                    frame,
                    () -> local.valid(System.nanoTime()) && local.grants.get(frame.workspaceId()) == generation,
                    null);
    }

    private void control(UserId user, LocalUser local, MembershipFrame change) {
        Thread.startVirtualThread(() -> {
            controls.acquireUninterruptibly();
            try {
                var workspace = new WorkspaceId(change.workspaceId());
                long start = System.nanoTime();
                boolean active = directory.isActiveMember(workspace, user);
                synchronized (local) {
                    if (!local.valid(System.nanoTime())
                            || start - local.snapshot <= 0
                            || start - local.points.getOrDefault(workspace, local.snapshot) <= 0) return;
                    local.points.put(workspace, start);
                    update(local, workspace, active, change.reason() == null ? null : change);
                }
            } catch (RuntimeException failure) {
                unavailable.increment();
            } finally {
                controls.release();
            }
        });
    }

    private void apply(LocalUser local, long start, Set<WorkspaceId> current) {
        if (local.admitted && start - local.snapshot <= 0) return;
        var all = new HashSet<>(local.grants.keySet());
        all.addAll(current);
        for (var workspace : all) {
            if (start - local.points.getOrDefault(workspace, start) < 0) continue;
            update(local, workspace, current.contains(workspace), null);
        }
        local.points.values().removeIf(t -> start - t >= 0);
        local.snapshot = start;
    }

    private record Exit(String reason) {}

    private void update(LocalUser local, WorkspaceId workspace, boolean active, MembershipFrame change) {
        if (active) {
            local.grants.computeIfAbsent(workspace, key -> new Object());
            return;
        }
        if (local.grants.remove(workspace) == null) return;
        var event = new Envelope<>(
                "membership.removed",
                change == null ? ids.generateId() : change.eventId(),
                workspace.value(),
                change == null ? clock.instant() : change.occurredAt(),
                new Exit(change == null ? null : change.reason()));
        var frame = new TextMessage(json.writeValueAsBytes(event));
        for (var session : local.sessions) session.send(frame, null);
    }

    private void tick(long now) {
        tick(now, now);
    }

    void tick(long now, long accountNow) {
        var memberships = new LinkedHashMap<UserId, LocalUser>();
        var statuses = new LinkedHashMap<UserId, LocalUser>();
        users.forEach((user, local) -> {
            if (!local.admitted || local.revoked) return;
            if (!local.valid(now) || accountNow - local.account >= ACCOUNT) {
                local.revoked = true;
                local.sessions.forEach(s -> Thread.startVirtualThread(() -> close(s, CloseCodes.RETRY)));
                return;
            }
            if (now - local.snapshot >= TimeUnit.SECONDS.toNanos(4)) memberships.put(user, local);
            if (accountNow - local.account >= TimeUnit.MINUTES.toNanos(4)) statuses.put(user, local);
        });
        refresh(memberships, refreshing, false);
        refresh(statuses, checking, true);
    }

    private void refresh(Map<UserId, LocalUser> pending, AtomicBoolean busy, boolean account) {
        if (pending.isEmpty() || !busy.compareAndSet(false, true)) return;
        Thread.startVirtualThread(() -> {
            try {
                var keys = List.copyOf(pending.keySet());
                for (int i = 0; i < keys.size(); i += 1000) {
                    var batch = keys.subList(i, Math.min(i + 1000, keys.size()));
                    try {
                        long start = System.nanoTime();
                        if (account) {
                            var active = accounts.active(batch);
                            for (var id : batch) accountResult(pending.get(id), start, active.contains(id));
                        } else {
                            var result = directory.activeWorkspaces(batch);
                            meters.timer("comms.realtime.membership.query")
                                    .record(System.nanoTime() - start, TimeUnit.NANOSECONDS);
                            meters.summary("comms.realtime.membership.rows")
                                    .record(result.values().stream()
                                            .mapToInt(Set::size)
                                            .sum());
                            for (var id : batch) {
                                var local = pending.get(id);
                                synchronized (local) {
                                    if (local.valid(System.nanoTime())) apply(local, start, result.get(id));
                                }
                            }
                        }
                    } catch (RuntimeException failure) {
                        unavailable.increment();
                    }
                }
            } finally {
                busy.set(false);
            }
        });
    }

    private void accountResult(LocalUser local, long start, boolean active) {
        synchronized (local) {
            if (!local.valid(System.nanoTime()) || start - local.account <= 0) return;
            if (active) {
                local.account = start;
                return;
            }
            local.revoked = true;
            var frame = new TextMessage(json.writeValueAsBytes(
                    new Envelope<>("session.revoked", ids.generateId(), null, clock.instant(), Map.of())));
            local.sessions.forEach(s -> s.finish(frame, CloseCodes.REVOKED));
        }
    }

    void delivered(ChannelFrame frame) {
        if (frame.type().message()) {
            meters.timer("comms.realtime.delivery", "type", frame.type().wire())
                    .record(Duration.between(frame.sourceTime(), clock.instant()));
        }
    }

    private void removeIfEmpty(UserId user, LocalUser local) {
        if (!local.sessions.isEmpty()) return;
        try {
            local.unsubscribe.run();
        } catch (RuntimeException ignored) {
            unavailable.increment();
        } finally {
            users.remove(user, local);
        }
    }

    void close(RealtimeSession session, CloseStatus status) {
        synchronized (session) {
            if (!session.markClosed()) return;
        }
        count.decrementAndGet();
        meters.counter("comms.realtime.closed", "reason", CloseCodes.reason(status))
                .increment();
        if (status == CloseCodes.SLOW || status == CloseCodes.RETRY)
            Thread.startVirtualThread(() -> session.disconnect(status));
        slots.release(session);
        var local = users.get(session.user);
        if (local != null) {
            synchronized (local) {
                if (local.sessions.remove(session)) removeIfEmpty(session.user, local);
            }
        }
        connected.remove(session);
        if (status != CloseCodes.SLOW && status != CloseCodes.RETRY) session.disconnect(status);
    }

    public void renewSlots() {
        var batch = List.copyOf(connected);
        if (batch.isEmpty()) return;
        long until = System.nanoTime() + lease;
        List<Object> replies;
        try {
            replies = slots.renew(batch);
        } catch (RuntimeException ignored) {
            unavailable.increment();
            replies = List.of();
        }
        for (int i = 0; i < batch.size(); i++) {
            var session = batch.get(i);
            if (i >= replies.size() || !Long.valueOf(1).equals(replies.get(i)) || !session.renew(until)) {
                Thread.startVirtualThread(() -> close(session, CloseCodes.RETRY));
            }
        }
    }
}
