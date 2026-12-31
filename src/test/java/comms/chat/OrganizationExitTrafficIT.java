package comms.chat;

import static java.util.concurrent.TimeUnit.*;
import static org.assertj.core.api.Assertions.*;
import static org.awaitility.Awaitility.await;

import comms.chat.internal.group.GroupService;
import comms.shared.*;
import fixture.chat.ChatRequests;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.*;

@ActiveProfiles("local")
@TestPropertySource(
        properties = {
            "spring.docker.compose.enabled=false",
            "management.server.port=0",
            "comms.load.timings=true",
            "management.metrics.distribution.percentiles.comms=0.5,0.95",
            "logging.level.root=WARN"
        })
class OrganizationExitTrafficIT extends HighQuotaSendFixture {
    @Autowired
    GroupService groups;

    @Autowired
    MeterRegistry meters;

    record Lag(UUID userId, int groups, double millis, java.time.Instant endedAt) {}

    void report(String label, List<Double> times) {
        var sorted = times.stream().sorted().toList();
        System.out.printf(
                Locale.ROOT,
                "TR07 %s n=%d p50=%.3f p95=%.3f max=%.3f ms%n",
                label,
                sorted.size(),
                sorted.get((sorted.size() - 1) / 2),
                sorted.get((int) Math.ceil(sorted.size() * .95) - 1),
                sorted.getLast());
    }

    @Test
    @Timeout(90)
    void mixed() throws Exception {
        var users = new ArrayList<>(List.of(a, b, admin));
        while (users.size() < 300) {
            var u = new ChatRequests(port);
            rows.put(
                    org,
                    u.user,
                    comms.identity.spi.OrganizationRole.MEMBER,
                    comms.identity.spi.MembershipStatus.ACTIVE);
            users.add(u);
        }
        var ids = new ArrayList<ConversationId>();
        for (int i = 0; i < 30; i++) {
            var others = new ArrayList<UserId>();
            for (int j = 0; j < 4; j++) others.add(users.get(20 + i * 4 + j).user);
            for (int j = 0; j < 5; j++) others.add(users.get(140 + (i + j) % 30).user);
            ids.add(new ConversationId(groups.create(org, users.get(i % 20).user, "Traffic", others)
                    .id()));
        }
        var boundaries = new ConcurrentHashMap<UUID, java.time.Instant>();
        var clients = new ConcurrentLinkedQueue<Double>();
        try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
            long start = System.nanoTime();
            var tasks = new ArrayList<Future<?>>();
            for (int i = 0; i < 1200; i++) {
                int index = i;
                NANOSECONDS.sleep(start + MILLISECONDS.toNanos(50L * i) - System.nanoTime());
                tasks.add(pool.submit(() -> {
                    int group = index % 30;
                    long begin = System.nanoTime();
                    var response = users.get(group % 20)
                            .send(
                                    org,
                                    ids.get(group).value(),
                                    Map.of("clientMessageId", UUID.randomUUID(), "text", "Traffic"));
                    clients.add((System.nanoTime() - begin) / 1e6);
                    body(response, 201);
                }));
                if (i % 40 == 0)
                    tasks.add(pool.submit(() -> tx.executeWithoutResult(status -> {
                        var target = users.get(140 + index / 40).user;
                        memberships.remove(admin.user, new comms.shared.OrgId(org.value()), target);
                        // ended_at is transaction time, possibly before the organization lock wait.
                        boundaries.put(
                                target.value(),
                                rows.jdbc()
                                        .sql("select clock_timestamp()")
                                        .query(java.sql.Timestamp.class)
                                        .single()
                                        .toInstant());
                    })));
                if (i % 120 == 0)
                    tasks.add(pool.submit(() -> {
                        int group = index / 120;
                        var user = users.get(170 + group).user;
                        var creator = users.get(group).user;
                        groups.add(org, creator, ids.get(group), List.of(user));
                        groups.remove(org, creator, ids.get(group), user);
                    }));
            }
            for (var task : tasks) task.get();
        }
        await().until(() -> ids.stream()
                        .mapToInt(id -> events.departures(id.value()).size())
                        .sum()
                == 160);
        var lags = owner.sql("""
select o.user_id,count(distinct m.conversation_id)::int as groups,
extract(epoch from max(m.created_at)-o.ended_at)*1000 as millis,o.ended_at
from org.membership o join chat.message m on m.workspace_id=o.org_id and m.system_event->'userIds'->>0=o.user_id::text
where o.workspace_id=? and m.system_event->>'type'='MEMBER_LEFT_WORKSPACE'
group by o.user_id,o.ended_at
""").param(org.value()).query(Lag.class).list();
        assertThat(lags).hasSize(30);
        report("client", List.copyOf(clients));
        report("cleanup", lags.stream().map(Lag::millis).toList());
        for (var name : List.of("comms.load.lock.wait", "comms.load.listener.wait", "comms.message.send")) {
            var timers = meters.find(name).timers();
            assertThat(timers).hasSize(name.endsWith("lock.wait") ? 3 : 1);
            for (var t : timers) {
                var p = t.takeSnapshot().percentileValues();
                System.out.printf(
                        Locale.ROOT,
                        "TR07 %s %s n=%d p50=%.3f p95=%.3f max=%.3f ms%n",
                        name,
                        Objects.toString(t.getId().getTag("lock"), ""),
                        t.count(),
                        p[0].value(MILLISECONDS),
                        p[1].value(MILLISECONDS),
                        t.max(MILLISECONDS));
            }
        }
        for (var lag : lags) {
            assertThat(lag.groups()).isEqualTo(5);
            assertThat(lag.millis()).isBetween(0d, 9999.999d);
        }
        for (var id : ids) {
            assertThat(events.posted(id.value())).hasSize(40);
            for (var post : events.posted(id.value()))
                for (var lag : lags)
                    if (!post.createdAt().isBefore(boundaries.get(lag.userId())))
                        assertThat(post.participantIds()).doesNotContain(new UserId(lag.userId()));
            assertThat(owner.sql("""
select count(*)=5 and count(*) filter(where role='CREATOR')=1
from chat.conversation_member where conversation_id=? and status='ACTIVE'
""").param(id.value()).query(Boolean.class).single())
                    .isTrue();
        }
    }
}
