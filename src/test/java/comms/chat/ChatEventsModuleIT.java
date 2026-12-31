package comms.chat;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import comms.PostgresTestConfiguration;
import comms.chat.events.*;
import comms.chat.internal.conversation.DirectConversationService;
import comms.chat.internal.message.MessageService;
import comms.identity.spi.*;
import comms.shared.*;
import fixture.organizations.MembershipRows;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.modulith.test.*;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

@org.springframework.test.context.TestPropertySource(properties = "comms.events.resubmission.cron=-")
@ApplicationModuleTest(mode = ApplicationModuleTest.BootstrapMode.DIRECT_DEPENDENCIES)
@Import({PostgresTestConfiguration.class, MembershipRows.class})
class ChatEventsModuleIT {
    @MockitoBean
    JwtDecoder decoder;

    @Test
    void onlyTheCreatorPublishes(
            Scenario scenario,
            PublishedEvents events,
            @Autowired MembershipRows rows,
            @Autowired DirectConversationService service) {
        var org = new WorkspaceId(UUID.randomUUID());
        var creator = new UserId(UUID.fromString("8f000000-0000-4000-8000-000000000001"));
        var peer = new UserId(UUID.fromString("10000000-0000-4000-8000-000000000002"));
        assertThat(creator.value()).isLessThan(peer.value());
        for (var user : List.of(creator, peer)) rows.put(org, user, OrganizationRole.MEMBER, MembershipStatus.ACTIVE);
        scenario.stimulate(() -> service.openDirect(org, creator, peer))
                .andWaitForEventOfType(ConversationCreated.class)
                .matching(e -> e.workspaceId().equals(org))
                .toArrive();
        var repeat = service.openDirect(org, peer, creator);
        assertThat(repeat.created()).isFalse();
        assertThat(events.ofType(ConversationCreated.class))
                .containsExactly(new ConversationCreated(
                        new ConversationId(repeat.conversation().id()),
                        org,
                        ConversationKind.DIRECT,
                        null,
                        creator,
                        List.of(peer, creator),
                        null,
                        repeat.conversation().createdAt()));
    }

    @Test
    void postedOnlyOnce(
            Scenario scenario,
            PublishedEvents events,
            @Autowired MembershipRows rows,
            @Autowired DirectConversationService conversations,
            @Autowired MessageService messages) {
        var org = new WorkspaceId(UUID.randomUUID());
        var sender = new UserId(UUID.randomUUID());
        var peer = new UserId(UUID.randomUUID());
        for (var user : List.of(sender, peer)) rows.put(org, user, OrganizationRole.MEMBER, MembershipStatus.ACTIVE);
        var id = new ConversationId(
                conversations.openDirect(org, sender, peer).conversation().id());
        var key = UUID.randomUUID();
        scenario.stimulate(() -> messages.send(org, sender, id, key, "Hello"))
                .andWaitForEventOfType(MessagePosted.class)
                .matching(e -> e.workspaceId().equals(org))
                .toArrive();
        rows.put(org, peer, OrganizationRole.MEMBER, MembershipStatus.LEFT);
        var retry = messages.send(org, sender, id, key, "Other");
        assertThat(retry.created()).isFalse();
        assertThatThrownBy(() -> messages.send(org, sender, id, UUID.randomUUID(), "Hello"))
                .hasMessage("PARTICIPANT_NOT_ACTIVE");
        assertThatThrownBy(() -> messages.send(org, sender, new ConversationId(UUID.randomUUID()), key, "Hello"))
                .hasMessage("CONVERSATION_NOT_FOUND");
        var participants = List.of(sender, peer).stream()
                .sorted(Comparator.comparing(u -> u.value().toString()))
                .toList();
        assertThat(events.ofType(MessagePosted.class))
                .containsExactly(new MessagePosted(
                        retry.message().id(),
                        id,
                        org,
                        1,
                        1,
                        sender,
                        participants,
                        "Hello",
                        retry.message().createdAt()));
    }

    @Test
    void readOnlyOnAdvance(
            Scenario scenario,
            PublishedEvents events,
            @Autowired MembershipRows rows,
            @Autowired DirectConversationService conversations,
            @Autowired MessageService messages,
            @Autowired comms.chat.internal.conversation.ReadStateService reads) {
        var org = new WorkspaceId(UUID.randomUUID());
        var sender = new UserId(UUID.randomUUID());
        var peer = new UserId(UUID.randomUUID());
        for (var user : List.of(sender, peer)) rows.put(org, user, OrganizationRole.MEMBER, MembershipStatus.ACTIVE);
        var id = new ConversationId(
                conversations.openDirect(org, sender, peer).conversation().id());
        var key = UUID.randomUUID();
        messages.send(org, sender, id, key, "Hello");
        scenario.stimulate(() -> reads.markRead(org, peer, id, 5))
                .andWaitForEventOfType(ConversationRead.class)
                .matching(e -> e.workspaceId().equals(org))
                .toArrive();
        reads.markRead(org, peer, id, 0);
        reads.markRead(org, peer, id, 1);
        assertThat(events.ofType(ConversationRead.class)).containsExactly(new ConversationRead(id, org, peer, 1));
    }

    @Test
    void editOnlyOnChange(
            Scenario scenario,
            PublishedEvents events,
            @Autowired MembershipRows rows,
            @Autowired DirectConversationService conversations,
            @Autowired MessageService messages,
            @Autowired comms.chat.internal.message.MessageChangeService changes) {
        var org = new WorkspaceId(UUID.randomUUID());
        var sender = new UserId(UUID.randomUUID());
        var peer = new UserId(UUID.randomUUID());
        for (var user : List.of(sender, peer)) rows.put(org, user, OrganizationRole.MEMBER, MembershipStatus.ACTIVE);
        var id = new ConversationId(
                conversations.openDirect(org, sender, peer).conversation().id());
        var key = UUID.randomUUID();
        var mid = messages.send(org, sender, id, key, "Hello").message().id();
        scenario.stimulate(() -> changes.edit(org, sender, id, mid, "Updated"))
                .andWaitForEventOfType(MessageEdited.class)
                .matching(e -> e.messageId().equals(mid))
                .toArrive();
        changes.edit(org, sender, id, mid, "Updated");
        assertThatThrownBy(() -> changes.edit(org, peer, id, mid, "Other")).hasMessage("FORBIDDEN");
        assertThatThrownBy(() -> changes.edit(org, sender, id, key, "Other")).hasMessage("MESSAGE_NOT_FOUND");
        assertThat(events.ofType(MessageEdited.class)).hasSize(1);
    }

    @Test
    void deleteOnce(
            Scenario scenario,
            PublishedEvents events,
            @Autowired MembershipRows rows,
            @Autowired DirectConversationService conversations,
            @Autowired MessageService messages,
            @Autowired comms.chat.internal.message.MessageChangeService changes) {
        var org = new WorkspaceId(UUID.randomUUID());
        var sender = new UserId(UUID.randomUUID());
        var peer = new UserId(UUID.randomUUID());
        for (var user : List.of(sender, peer)) rows.put(org, user, OrganizationRole.MEMBER, MembershipStatus.ACTIVE);
        var id = new ConversationId(
                conversations.openDirect(org, sender, peer).conversation().id());
        var key = UUID.randomUUID();
        var mid = messages.send(org, sender, id, key, "Hello").message().id();
        scenario.stimulate(() -> changes.delete(org, sender, id, mid))
                .andWaitForEventOfType(MessageDeleted.class)
                .matching(e -> e.messageId().equals(mid))
                .toArrive();
        changes.delete(org, sender, id, mid);
        assertThatThrownBy(() -> changes.edit(org, sender, id, mid, "Other")).hasMessage("MESSAGE_DELETED");
        assertThat(events.ofType(MessageDeleted.class)).hasSize(1);
        assertThat(events.ofType(MessageEdited.class)).isEmpty();
    }
}
