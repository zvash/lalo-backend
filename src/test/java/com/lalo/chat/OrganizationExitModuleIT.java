package com.lalo.chat;

import static org.assertj.core.api.Assertions.*;
import static org.awaitility.Awaitility.await;
import static org.mockito.Mockito.*;

import com.lalo.PostgresTestConfiguration;
import com.lalo.chat.events.*;
import com.lalo.chat.internal.group.*;
import com.lalo.identity.spi.*;
import com.lalo.organizations.events.*;
import com.lalo.shared.*;
import fixture.organizations.MembershipRows;
import java.util.*;
import java.util.concurrent.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.*;
import org.junit.jupiter.params.provider.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.modulith.events.EventPublication.Status;
import org.springframework.modulith.events.ResubmissionOptions;
import org.springframework.modulith.test.*;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.support.TransactionTemplate;

@org.springframework.test.context.TestPropertySource(properties = "lalo.events.resubmission.cron=-")
@ApplicationModuleTest(mode = ApplicationModuleTest.BootstrapMode.DIRECT_DEPENDENCIES)
@Import({PostgresTestConfiguration.class, MembershipRows.class})
class OrganizationExitModuleIT {
    @MockitoBean
    JwtDecoder decoder;

    @Autowired
    MembershipRows rows;

    @Autowired
    GroupService groups;

    @Autowired
    OrganizationExits exits;

    @Autowired
    TransactionTemplate tx;

    final OrgId org = new OrgId(UUID.randomUUID());
    final UserId a = new UserId(UUID.randomUUID()), b = new UserId(UUID.randomUUID());

    @BeforeEach
    void setup() {
        for (var u : List.of(a, b)) rows.put(org, u, OrganizationRole.MEMBER, MembershipStatus.ACTIVE);
    }

    ConversationId create() {
        return new ConversationId(groups.create(org, a, "Sample", List.of(b)).id());
    }

    MemberRemoved exit(RemovalReason reason) {
        rows.put(org, a, OrganizationRole.MEMBER, MembershipStatus.LEFT);
        return new MemberRemoved(org, a, reason);
    }

    @ParameterizedTest
    @EnumSource(RemovalReason.class)
    void allGroups(RemovalReason reason, Scenario scenario, PublishedEvents events) {
        var ids = List.of(create(), create(), create());
        var event = exit(reason);
        scenario.publish(event)
                .andWaitForEventOfType(GroupMembersRemoved.class)
                .matching(e -> e.conversationId().equals(ids.getLast()))
                .toArrive();
        tx.executeWithoutResult(s -> exits.run(event));
        assertThat(events.ofType(GroupMembersRemoved.class))
                .extracting(GroupMembersRemoved::conversationId)
                .containsExactlyElementsOf(ids);
        for (var e : events.ofType(GroupMembersRemoved.class)) {
            assertThat(e.actorId()).isNull();
            assertThat(e.reason()).isEqualTo(GroupRemovalReason.LEFT_ORGANIZATION);
            assertThat(e.memberIds()).containsExactly(b);
            assertThat(e.creatorId()).isEqualTo(b);
            assertThat(e.memberCount()).isOne();
            assertThat(e.systemMessages())
                    .extracting(SystemMessage::type)
                    .containsExactly(SystemEventType.MEMBER_LEFT_ORGANIZATION, SystemEventType.CREATOR_CHANGED);
        }
    }

    @org.springframework.test.context.bean.override.mockito.MockitoSpyBean
    com.lalo.chat.internal.store.ConversationMemberRepository members;

    @Test
    void retryAfterSecondGroupFails(
            Scenario scenario,
            PublishedEvents events,
            @Autowired org.springframework.modulith.events.core.EventPublicationRepository publications,
            @Autowired org.springframework.modulith.events.FailedEventPublications failed,
            @Autowired io.micrometer.core.instrument.MeterRegistry meters) {
        var first = create();
        var second = create();
        var last = create();
        var timer = meters.timer("lalo.group.change", "type", "org-exit");
        long before = timer.count();
        doThrow(new IllegalStateException("Second group"))
                .doCallRealMethod()
                .when(members)
                .activeRow(org, second, a);
        scenario.publish(exit(RemovalReason.REMOVED))
                .andWaitForStateChange(() -> publications.countByStatus(Status.FAILED) > 0)
                .andVerify(value -> assertThat(value).isTrue());
        assertThat(timer.count()).isEqualTo(before + 1);
        failed.resubmit(ResubmissionOptions.defaults().withMinAge(java.time.Duration.ZERO));
        await().until(() -> publications.findIncompletePublications().isEmpty());
        verify(members, times(1)).activeRow(org, first, a);
        verify(members, times(2)).activeRow(org, second, a);
        verify(members, times(1)).activeRow(org, last, a);
        assertThat(timer.count()).isEqualTo(before + 3);
    }

    @Test
    void concurrentClosure(@Autowired com.lalo.chat.internal.store.OrgScope scope) throws Exception {
        var id = create();
        groups.leave(org, b, id);
        var event = exit(RemovalReason.LEFT);
        try (var pool = Executors.newVirtualThreadPerTaskExecutor()) {
            Runnable work = () -> tx.executeWithoutResult(s -> exits.run(event));
            var first = pool.submit(work);
            var second = pool.submit(work);
            first.get(10, TimeUnit.SECONDS);
            second.get(10, TimeUnit.SECONDS);
        }
        tx.executeWithoutResult(s -> {
            scope.enter(org);
            assertThat(rows.jdbc()
                            .sql(
                                    "select count(*) from chat.conversation where id=? and status='CLOSED' and member_count=0 and closed_at=last_message_at and last_seq=3")
                            .param(id.value())
                            .query(Integer.class)
                            .single())
                    .isOne();
        });
    }
}
