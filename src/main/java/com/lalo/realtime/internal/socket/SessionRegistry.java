package com.lalo.realtime.internal.socket;

import com.lalo.organizations.MemberDirectory;
import com.lalo.realtime.internal.RealtimeProperties;
import com.lalo.realtime.internal.envelope.Envelope;
import com.lalo.realtime.internal.fanout.ChannelFrame;
import com.lalo.realtime.internal.fanout.ChannelSubscriber;
import com.lalo.shared.OrgId;
import com.lalo.shared.UserId;
import com.lalo.shared.UuidV7;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArraySet;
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
        volatile Set<OrgId> organizations = Set.of();
        Runnable unsubscribe = () -> {};
    }

    private final ConcurrentHashMap<UserId, LocalUser> users = new ConcurrentHashMap<>();
    private final Set<RealtimeSession> connected = ConcurrentHashMap.newKeySet();
    private final SessionSlots slots;
    private final ChannelSubscriber channels;
    private final MemberDirectory directory;
    private final Clock clock;
    private final UuidV7 ids;
    private final ObjectMapper json;
    private final MeterRegistry meters;
    private final Counter unavailable;
    private final AtomicInteger count;
    private final long lease;

    SessionRegistry(
            SessionSlots slots,
            ChannelSubscriber channels,
            MemberDirectory directory,
            Clock clock,
            UuidV7 ids,
            ObjectMapper json,
            MeterRegistry meters,
            RealtimeProperties settings) {
        this.slots = slots;
        this.channels = channels;
        this.directory = directory;
        this.clock = clock;
        this.ids = ids;
        this.json = json;
        this.meters = meters;
        unavailable = meters.counter("lalo.realtime.unavailable");
        count = meters.gauge("lalo.realtime.connections", new AtomicInteger());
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
            register(session);
        } catch (RuntimeException ignored) {
            unavailable.increment();
            close(session, CloseCodes.RETRY);
        }
    }

    private void register(RealtimeSession session) {
        var user = session.user;
        while (session.live()) {
            var local = users.computeIfAbsent(user, ignored -> new LocalUser());
            synchronized (local) {
                // A last close may have removed this entry while we waited.
                if (users.get(user) != local) continue;
                try {
                    if (local.sessions.isEmpty())
                        local.unsubscribe = channels.subscribe(user, frame -> deliver(local, frame));
                    var current = directory.activeOrganizations(user);
                    var payload = new Envelope.Ready(
                            25000, current.stream().map(OrgId::value).sorted().toList());
                    var frame = new TextMessage(json.writeValueAsBytes(
                            new Envelope<>("session.ready", ids.generateId(), null, clock.instant(), payload)));
                    if (!session.live()) break;
                    local.organizations = current;
                    session.send(frame, null);
                    local.sessions.add(session);
                    connected.add(session);
                    session.start();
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
        if (!local.organizations.contains(frame.orgId())) {
            meters.counter("lalo.realtime.dropped", "reason", "organization").increment();
            return;
        }
        for (var session : local.sessions) session.send(frame.payload(), frame);
    }

    void delivered(ChannelFrame frame) {
        if (frame.type().message()) {
            meters.timer("lalo.realtime.delivery", "type", frame.type().wire())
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
        meters.counter("lalo.realtime.closed", "reason", CloseCodes.reason(status))
                .increment();
        if (status == CloseCodes.SLOW) Thread.startVirtualThread(() -> session.disconnect(status));
        slots.release(session);
        var local = users.get(session.user);
        if (local != null) {
            synchronized (local) {
                if (local.sessions.remove(session)) removeIfEmpty(session.user, local);
            }
        }
        connected.remove(session);
        if (status != CloseCodes.SLOW) session.disconnect(status);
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
