package com.lalo.chat;

import static com.lalo.identity.spi.MembershipStatus.*;
import static com.lalo.identity.spi.OrganizationRole.*;
import static org.assertj.core.api.Assertions.*;

import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.TestPropertySource;

@TestPropertySource(properties = "lalo.chat.groups.max-members=4")
class GroupCreateIT extends GroupFixture {
    @Autowired
    io.micrometer.core.instrument.MeterRegistry meters;

    @Test
    void createAndReplay() {
        var timer = meters.timer("lalo.group.change", "type", "create");
        var before = timer.count();
        var ids = List.of(admin.user.value(), b.user.value(), member().user.value());
        var response = create(a, "  T\u0000eam  ", ids, key);
        var view = created(response);
        var id = UUID.fromString(view.get("id").asString());
        assertThat(view.get("name").asString()).isEqualTo("Team");
        assertThat(view.get("creatorId").asString()).isEqualTo(a.user.value().toString());
        assertThat(view.get("memberCount").asInt()).isEqualTo(4);
        assertThat(view.get("lastSeq").asLong()).isOne();
        assertThat(view.get("lastReadSeq").asLong()).isOne();
        assertThat(view.get("unreadCount").asLong()).isZero();
        assertThat(view.at("/lastMessage/system/type").asString()).isEqualTo("groupCreated");
        assertThat(view.get("createdAt")).isEqualTo(view.get("lastMessageAt"));
        assertThat(detail(b, id).get("unreadCount").asInt()).isOne();
        var system = history(b, id).at("/0/system");
        assertThat(system.get("actorId").asString()).isEqualTo(a.user.value().toString());
        assertThat(system.get("userIds").valueStream().map(n -> n.asString()).toList())
                .containsExactlyElementsOf(
                        ids.stream().map(UUID::toString).sorted().toList());
        assertThat(owner.sql(
                                "select count(*) from chat.conversation_member where conversation_id=? and joined_seq=1 and added_by=? and last_read_seq=case when role='CREATOR' then 1 else 0 end")
                        .params(id, a.user.value())
                        .query(Integer.class)
                        .single())
                .isEqualTo(4);
        var retry = create(a, "  T\u0000eam  ", ids, key);
        assertThat(created(retry)).isEqualTo(view);
        assertThat(retry.getHeaders().getFirst("Idempotent-Replayed")).isEqualTo("true");
        problem(create(a, "Another", ids, key), 422, "IDEMPOTENCY_KEY_REUSED");
        problem(
                create(
                        a,
                        "Large",
                        List.of(b.user.value(), admin.user.value(), UUID.randomUUID(), UUID.randomUUID()),
                        UUID.randomUUID()),
                409,
                "GROUP_FULL");
        assertThat(timer.count()).isEqualTo(before + 1);
        assertThat(events.count(org)).isEqualTo(2);
    }

    @Test
    void validation() {
        String name = "سلام" + "😀".repeat(76);
        for (int i = 0; i < 2; i++) created(create(a, name, List.of(b.user.value()), UUID.randomUUID()));
        for (var invalid : List.of(name + "x", "x\u2028y", " "))
            problem(create(a, invalid, List.of(b.user.value()), UUID.randomUUID()), 400, "VALIDATION_FAILED");
        for (var invalid : List.of(
                List.of(),
                Arrays.asList(b.user.value(), null),
                List.of("bad"),
                List.of(a.user.value()),
                List.of(b.user.value(), b.user.value()))) {
            var token = UUID.randomUUID();
            problem(create(a, "Test", invalid, token), 400, "VALIDATION_FAILED");
            assertThat(create(a, "Test", invalid, token).getHeaders().getFirst("Idempotent-Replayed"))
                    .isEqualTo("true");
        }
    }

    @Test
    void ineligible() {
        rows.put(org, b.user, MEMBER, LEFT);
        rows.put(org, admin.user, MEMBER, REMOVED);
        var ids = List.of(b.user.value(), admin.user.value(), UUID.randomUUID());
        var denied = problem(create(a, "Private", ids, key), 422, "NOT_ACTIVE_MEMBERS");
        assertThat(denied.get("errors").size()).isEqualTo(3);
        for (var id : ids) assertThat(denied.toString()).doesNotContain(id.toString());
        assertThat(events.count(org)).isOne();
    }

    @Test
    void indexedErrors() {
        for (var reason : List.of("NOT_NULL", "SELF", "DUPLICATE", "INVALID_FORMAT")) {
            var invalid =
                    switch (reason) {
                        case "NOT_NULL" -> null;
                        case "SELF" -> a.user.value();
                        case "DUPLICATE" -> b.user.value();
                        default -> "bad";
                    };
            var error = problem(
                            create(
                                    a,
                                    "Team",
                                    Arrays.asList(b.user.value(), admin.user.value(), invalid),
                                    UUID.randomUUID()),
                            400,
                            "VALIDATION_FAILED")
                    .at("/errors/0");
            assertThat(error.get("field").asString()).isEqualTo("memberIds[2]");
            assertThat(error.get("reason").asString()).isEqualTo(reason);
        }
    }
}
