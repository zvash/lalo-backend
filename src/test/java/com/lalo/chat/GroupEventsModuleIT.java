package com.lalo.chat;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.lalo.PostgresTestConfiguration;
import com.lalo.chat.events.ConversationCreated;
import com.lalo.chat.events.GroupMembersAdded;
import com.lalo.chat.events.GroupMembersRemoved;
import com.lalo.chat.events.GroupUpdated;
import com.lalo.chat.internal.group.GroupService;
import com.lalo.identity.spi.MembershipStatus;
import com.lalo.identity.spi.OrganizationRole;
import com.lalo.shared.ApiException;
import com.lalo.shared.ConversationId;
import com.lalo.shared.OrgId;
import com.lalo.shared.UserId;
import fixture.organizations.MembershipRows;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.modulith.test.*;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

@org.springframework.test.context.TestPropertySource(properties = "lalo.events.resubmission.cron=-")
@ApplicationModuleTest(mode = ApplicationModuleTest.BootstrapMode.DIRECT_DEPENDENCIES)
@Import({PostgresTestConfiguration.class, MembershipRows.class})
class GroupEventsModuleIT {
    @MockitoBean
    JwtDecoder decoder;

    @Test
    void changes(
            Scenario scenario,
            PublishedEvents events,
            @Autowired MembershipRows rows,
            @Autowired GroupService service) {
        var org = new OrgId(UUID.randomUUID());
        var a = new UserId(UUID.randomUUID());
        var b = new UserId(UUID.randomUUID());
        for (var user : List.of(a, b)) rows.put(org, user, OrganizationRole.MEMBER, MembershipStatus.ACTIVE);
        assertThatThrownBy(() -> service.create(org, a, "Test", List.of(new UserId(UUID.randomUUID()))))
                .isInstanceOf(ApiException.class);
        scenario.stimulate(() -> service.create(org, a, "Test", List.of(b)))
                .andWaitForEventOfType(ConversationCreated.class)
                .matching(e -> e.orgId().equals(org))
                .toArrive();
        assertThat(events.ofType(ConversationCreated.class)).singleElement().satisfies(e -> {
            assertThat(e.memberIds()).containsExactlyInAnyOrder(a, b);
            assertThat(e.creatorId()).isEqualTo(a);
            assertThat(e.systemMessage().createdAt()).isEqualTo(e.createdAt());
            assertThat(e.systemMessage().userIds()).containsExactly(b);
        });
    }

    @Test
    void addOnce(
            Scenario scenario,
            PublishedEvents events,
            @Autowired MembershipRows rows,
            @Autowired GroupService service) {
        var org = new OrgId(UUID.randomUUID());
        var a = new UserId(UUID.randomUUID());
        var b = new UserId(UUID.randomUUID());
        var c = new UserId(UUID.randomUUID());
        for (var user : List.of(a, b, c)) rows.put(org, user, OrganizationRole.MEMBER, MembershipStatus.ACTIVE);
        var id = new ConversationId(service.create(org, a, "Test", List.of(b)).id());
        scenario.stimulate(() -> service.add(org, b, id, List.of(c)))
                .andWaitForEventOfType(GroupMembersAdded.class)
                .toArrive();
        service.add(org, b, id, List.of(c));
        assertThat(events.ofType(GroupMembersAdded.class)).singleElement().satisfies(e -> {
            assertThat(e.name()).isEqualTo("Test");
            assertThat(e.creatorId()).isEqualTo(a);
            assertThat(e.memberCount()).isEqualTo(3);
            assertThat(e.addedUserIds()).containsExactly(c);
            assertThat(e.actorId()).isEqualTo(b);
            assertThat(e.memberIds()).containsExactlyInAnyOrder(a, b, c);
        });
        scenario.stimulate(() -> service.remove(org, a, id, c))
                .andWaitForEventOfType(GroupMembersRemoved.class)
                .toArrive();
        assertThat(events.ofType(GroupMembersRemoved.class)).singleElement().satisfies(e -> {
            assertThat(e.name()).isEqualTo("Test");
            assertThat(e.creatorId()).isEqualTo(a);
            assertThat(e.memberCount()).isEqualTo(2);
        });
    }

    @Test
    void renameAndSuccession(
            Scenario scenario,
            PublishedEvents events,
            @Autowired MembershipRows rows,
            @Autowired GroupService service) {
        var org = new OrgId(UUID.randomUUID());
        var a = new UserId(UUID.randomUUID());
        var b = new UserId(UUID.randomUUID());
        for (var user : List.of(a, b)) rows.put(org, user, OrganizationRole.MEMBER, MembershipStatus.ACTIVE);
        var id = new ConversationId(service.create(org, a, "Test", List.of(b)).id());
        scenario.stimulate(() -> service.rename(org, a, id, "New"))
                .andWaitForEventOfType(GroupUpdated.class)
                .toArrive();
        service.rename(org, a, id, "New");
        assertThat(events.ofType(GroupUpdated.class)).singleElement().satisfies(e -> {
            assertThat(e.name()).isEqualTo("New");
            assertThat(e.creatorId()).isEqualTo(a);
            assertThat(e.memberCount()).isEqualTo(2);
        });
        scenario.stimulate(() -> service.leave(org, a, id))
                .andWaitForEventOfType(GroupMembersRemoved.class)
                .toArrive();
        assertThat(events.ofType(GroupMembersRemoved.class)).singleElement().satisfies(e -> {
            assertThat(e.name()).isEqualTo("New");
            assertThat(e.creatorId()).isEqualTo(b);
            assertThat(e.memberCount()).isOne();
            assertThat(e.newCreatorId()).isEqualTo(b);
            assertThat(e.systemMessages()).hasSize(2);
        });
        service.leave(org, b, id);
        assertThat(events.ofType(GroupMembersRemoved.class))
                .filteredOn(e -> e.memberCount() == 0)
                .singleElement()
                .satisfies(e -> {
                    assertThat(e.name()).isEqualTo("New");
                    assertThat(e.creatorId()).isNull();
                    assertThat(e.memberIds()).isEmpty();
                });
    }
}
