package comms.chat;

import static comms.identity.spi.MembershipStatus.*;
import static comms.identity.spi.OrganizationRole.*;
import static org.assertj.core.api.Assertions.*;
import static org.awaitility.Awaitility.await;

import comms.chat.events.MessagePosted;
import comms.chat.events.SystemEventType;
import comms.chat.internal.group.SystemEvents;
import comms.shared.UserId;
import fixture.chat.ChatRequests;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Supplier;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.TestPropertySource;

@TestPropertySource(
        properties = {
            "comms.rate-limits.policies.message-send.key=user",
            "comms.rate-limits.policies.message-send.limits[0].capacity=10000",
            "comms.rate-limits.policies.message-send.limits[0].period=1s",
            "comms.rate-limits.policies.group-create.key=user",
            "comms.rate-limits.policies.group-create.limits[0].capacity=10000",
            "comms.rate-limits.policies.group-create.limits[0].period=1h",
            "comms.rate-limits.policies.group-add.key=user",
            "comms.rate-limits.policies.group-add.limits[0].capacity=10000",
            "comms.rate-limits.policies.group-add.limits[0].period=1h"
        })
class GroupConcurrencyIT extends GroupFixture {
    private final Map<Long, UserId> pending = new HashMap<>();
    private final Random random = new Random(14);

    private ChatRequests pick(List<ChatRequests> pool) {
        return pool.get(random.nextInt(pool.size()));
    }

    private Map<UUID, String> active(UUID id) {
        var result = new HashMap<UUID, String>();
        owner.sql("select user_id,role from chat.conversation_member where conversation_id=? and status='ACTIVE'")
                .param(id)
                .query((rs, i) -> result.put(rs.getObject(1, UUID.class), rs.getString(2)))
                .list();
        return result;
    }

    @Test
    void simultaneousChanges() throws Exception {
        var users = new ArrayList<>(List.of(a, b, admin));
        while (users.size() < 12) users.add(member());
        var id = createGroup(a, users.subList(1, 7).toArray(ChatRequests[]::new));
        var stop = new AtomicBoolean();
        try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
            var poller = pool.submit(() -> {
                while (!stop.get()) {
                    assertThat(owner.sql("""
 select (select count(*) from chat.conversation_member where conversation_id=c.id and status='ACTIVE' and role='CREATOR')=
 case when member_count>0 then 1 else 0 end from chat.conversation c where id=?
 """).param(id).query(Boolean.class).single())
                            .isTrue();
                    Thread.sleep(4);
                }
                return true;
            });
            try {
                var extra = member();
                for (int round = 0; round < 10; round++) {
                    if (round > 0)
                        tx.executeWithoutResult(s -> memberships.join(
                                new comms.shared.OrgId(org.value()),
                                extra.user,
                                comms.organizations.events.MemberRole.MEMBER));
                    var roles = active(id);
                    var current = users.stream()
                            .filter(u -> roles.containsKey(u.user.value()))
                            .toList();
                    var outside = users.stream()
                            .filter(u -> !roles.containsKey(u.user.value()))
                            .toList();
                    var creator = current.stream()
                            .filter(u -> "CREATOR".equals(roles.get(u.user.value())))
                            .findFirst()
                            .orElseThrow();
                    addPeople(creator, id, extra);
                    var jobs = new ArrayList<Supplier<ResponseEntity<String>>>();
                    for (int i = 0; i < 20; i++) {
                        var sender = pick(users);
                        jobs.add(() ->
                                sender.send(org, id, Map.of("clientMessageId", UUID.randomUUID(), "text", "Race")));
                    }
                    for (int i = 0; i < 4; i++) {
                        var actor = pick(current);
                        var target = pick(outside.isEmpty() ? current : outside);
                        jobs.add(() -> add(actor, id, UUID.randomUUID(), List.of(target.user.value())));
                    }
                    var targets = current.stream().filter(u -> u != creator).toList();
                    for (int i = 0; i < 3; i++) {
                        var target = targets.isEmpty() ? pick(outside) : pick(targets);
                        jobs.add(() -> remove(creator, id, target.user.value()));
                        var leaver = (i == 0 && round % 3 == 0 && current.size() > 5) ? creator : target;
                        jobs.add(() -> leave(leaver, id));
                    }
                    var gate = new CyclicBarrier(jobs.size() + 1);
                    var removal = pool.submit(() -> {
                        gate.await(10, TimeUnit.SECONDS);
                        return tx.execute(s -> {
                            memberships.remove(admin.user, new comms.shared.OrgId(org.value()), extra.user);
                            return rows.jdbc()
                                    .sql("select clock_timestamp()")
                                    .query(java.sql.Timestamp.class)
                                    .single()
                                    .toInstant();
                        });
                    });
                    var tasks = jobs.stream()
                            .map(job -> pool.submit(() -> {
                                gate.await(10, TimeUnit.SECONDS);
                                return job.get();
                            }))
                            .toList();
                    for (var task : tasks) {
                        var reply = task.get(30, TimeUnit.SECONDS);
                        var status = reply.getStatusCode().value();
                        if (status >= 400)
                            assertThat(status + " "
                                            + JSON.readTree(reply.getBody())
                                                    .get("code")
                                                    .asString())
                                    .isIn(
                                            "403 NOT_GROUP_CREATOR",
                                            "403 REMOVED_BY_CREATOR",
                                            "404 NOT_A_GROUP_MEMBER",
                                            "404 CONVERSATION_NOT_FOUND",
                                            "409 CANNOT_REMOVE_SELF");
                        else assertThat(status).isIn(200, 201, 204);
                    }
                    var boundary = removal.get(10, TimeUnit.SECONDS);
                    await().until(() -> !active(id).containsKey(extra.user.value()));
                    var departure = events.departures(id).stream()
                            .filter(e -> e.removedUserIds().contains(extra.user))
                            .toList();
                    assertThat(departure).hasSize(round + 1);
                    long end = departure.getLast().systemMessages().getFirst().seq();
                    for (var item : owner.sql(
                                    "select seq,created_at,sender_id,system_event::text as payload from chat.message where conversation_id=? and seq<? and created_at>=?")
                            .params(id, end, java.sql.Timestamp.from(boundary))
                            .query(Item.class)
                            .list()) pending.put(item.seq(), extra.user);
                }
            } finally {
                stop.set(true);
                assertThat(poller.get()).isTrue();
            }
        }
        reconstruct(id);
    }

    record Item(long seq, Instant createdAt, UUID senderId, String payload) {}

    void reconstruct(UUID id) {
        var rows = owner.sql(
                        "select seq,created_at,sender_id,system_event::text as payload from chat.message where conversation_id=? order by seq")
                .param(id)
                .query(Item.class)
                .list();
        var posted = new HashMap<Long, MessagePosted>();
        for (var e : events.posted(id)) posted.put(e.seq(), e);
        var changes = new HashMap<Long, List<UserId>>();
        for (var e : events.creations(id)) changes.put(1L, e.memberIds());
        for (var e : events.additions(id)) changes.put(e.systemMessage().seq(), e.memberIds());
        for (var e : events.departures(id))
            changes.put(e.systemMessages().getLast().seq(), e.memberIds());
        var joined = new HashMap<UserId, Long>();
        UserId creator = null;
        long seq = 0;
        Instant last = Instant.MIN;
        for (var item : rows) {
            assertThat(item.seq()).isEqualTo(++seq);
            assertThat(item.createdAt()).isAfterOrEqualTo(last);
            last = item.createdAt();
            if (item.payload() == null) {
                var e = posted.remove(seq);
                assertThat(e.senderId().value()).isEqualTo(item.senderId());
                assertThat(joined).containsKey(e.senderId());
                assertThat(e.participantIds()).containsExactlyElementsOf(ordered(joined, seq));
                continue;
            }
            var change = SystemEvents.read(item.payload());
            switch (change.type()) {
                case GROUP_CREATED -> {
                    creator = change.actorId();
                    joined.put(creator, seq);
                    for (var u : change.userIds()) joined.put(u, seq);
                }
                case MEMBERS_ADDED -> {
                    assertThat(joined).containsKey(change.actorId());
                    for (var u : change.userIds())
                        assertThat(joined.put(u, seq)).isNull();
                }
                case MEMBER_LEFT_WORKSPACE, MEMBER_LEFT, MEMBER_REMOVED -> {
                    if (change.type() == SystemEventType.MEMBER_REMOVED)
                        assertThat(change.actorId()).isEqualTo(creator);
                    var user = change.userIds().getFirst();
                    assertThat(joined.remove(user)).isNotNull();
                    if (user.equals(creator)) {
                        creator = null;
                        if (!joined.isEmpty()) continue;
                    }
                }
                case CREATOR_CHANGED -> {
                    assertThat(creator).isNull();
                    var excluded = pending.get(seq);
                    creator = joined.keySet().stream()
                            .filter(u -> joined.size() == 1 || !u.equals(excluded))
                            .min(Comparator.<UserId, Long>comparing(joined::get)
                                    .thenComparing(u -> u.value().toString()))
                            .orElseThrow();
                    assertThat(change.userIds()).containsExactly(creator);
                }
                default -> throw new AssertionError();
            }
            assertThat(changes.remove(seq)).containsExactlyElementsOf(ordered(joined, seq));
        }
        assertThat(posted).isEmpty();
        assertThat(changes).isEmpty();
        var roles = active(id);
        assertThat(roles).hasSize(joined.size());
        for (var entry : joined.entrySet()) {
            var uid = entry.getKey();
            assertThat(roles.get(uid.value())).isEqualTo(uid.equals(creator) ? "CREATOR" : "MEMBER");
            assertThat(owner.sql(
                                    "select joined_seq from chat.conversation_member where conversation_id=? and user_id=?")
                            .params(id, uid.value())
                            .query(Long.class)
                            .single())
                    .isEqualTo(entry.getValue());
        }
        assertThat(owner.sql(
                                "select count(*) from chat.conversation where id=? and last_seq=? and member_count=? and (closed_at is not null)=(member_count=0)")
                        .params(id, seq, joined.size())
                        .query(Integer.class)
                        .single())
                .isOne();
    }

    List<UserId> ordered(Map<UserId, Long> joined, long seq) {
        return joined.keySet().stream()
                .filter(u -> !u.equals(pending.get(seq)))
                .sorted(Comparator.comparing(u -> u.value().toString()))
                .toList();
    }

    @Test
    void editsExcludeDepartures() {
        var group = createGroup(a, b, admin);
        var mid = post(group);
        done(remove(a, group, b.user.value()));
        body(a.edit(org, group, mid, Map.of("text", "Changed")), 200);
        done(leave(admin, group));
        body(a.deleteMessage(org, group, mid), 200);
        assertThat(events.edits(group).getFirst().participantIds()).containsExactlyInAnyOrder(a.user, admin.user);
        assertThat(events.deletes(group).getFirst().participantIds()).containsExactly(a.user);
    }
}
