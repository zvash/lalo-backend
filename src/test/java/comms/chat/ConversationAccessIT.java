package comms.chat;

import static org.assertj.core.api.Assertions.*;

import comms.chat.events.ConversationKind;
import comms.chat.internal.store.*;
import comms.identity.spi.MembershipStatus;
import comms.identity.spi.OrganizationRole;
import comms.shared.*;
import fixture.chat.ChatRows;
import fixture.identity.AccessWebTest;
import fixture.organizations.MembershipRows;
import java.util.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Import;
import org.springframework.transaction.support.TransactionTemplate;

@AccessWebTest
@Import(ChatRows.class)
class ConversationAccessIT {
    @Autowired
    ChatRows rows;

    @Autowired
    ConversationAccess access;

    @Autowired
    ConversationLock lock;

    @Autowired
    WorkspaceScope scope;

    @Autowired
    TransactionTemplate tx;

    private final WorkspaceId org = new WorkspaceId(UUID.randomUUID());
    private final WorkspaceId other = new WorkspaceId(UUID.randomUUID());
    private final UserId user = new UserId(UUID.randomUUID());

    @BeforeEach
    void join(@Autowired MembershipRows memberships) {
        memberships.put(org, user, OrganizationRole.MEMBER, MembershipStatus.ACTIVE);
    }

    @Test
    @DisplayName("CHT-12 Scoped DM lookup survives peer exit")
    void directLookup(@Autowired MembershipRows memberships) {
        var peer = new UserId(UUID.randomUUID());
        memberships.put(org, peer, OrganizationRole.MEMBER, MembershipStatus.ACTIVE);
        var id = rows.direct(org, user, 1, peer.value());
        assertThat(access.directConversationId(org, user, peer)).contains(id);
        assertThat(access.directConversationId(org, peer, user)).contains(id);
        assertThat(access.directConversationId(other, user, peer)).isEmpty();
        assertThat(access.directConversationId(org, user, user)).isEmpty();
        assertThat(access.directConversationId(org, new UserId(UUID.randomUUID()), peer))
                .isEmpty();
        memberships.put(org, peer, OrganizationRole.MEMBER, MembershipStatus.LEFT);
        assertThat(access.directConversationId(org, user, peer)).contains(id);
    }

    @AfterEach
    void cleanup() {
        rows.clear(org);
        rows.clear(other);
    }

    @Test
    void newestFirstWithIdTiebreakAndEmptyLast() {
        var empty = rows.direct(org, user, null);
        var first = rows.direct(org, user, 1);
        var second = rows.direct(org, user, 1);
        var latest = rows.direct(org, user, 2);
        var tied = List.of(first, second).stream()
                .sorted(Comparator.comparing((ConversationId id) -> id.value().toString())
                        .reversed())
                .toList();
        assertThat(access.activeConversationIds(org, user))
                .containsExactly(latest, tied.getFirst(), tied.getLast(), empty);
        assertThat(access.isParticipant(org, user, empty)).isTrue();
    }

    @Test
    void requiresBothActiveRowsInTheRequestedOrganization() {
        var active = rows.group(org, user, false, false);
        var ended = rows.group(org, user, false, true);
        // Keep the membership active to test the conversation status independently.
        var closed = rows.group(org, user, true, false);
        var foreign = rows.direct(other, user, 1);
        var unrelated = rows.direct(org, new UserId(UUID.randomUUID()), 1);
        var missing = new ConversationId(UUID.randomUUID());
        assertThat(access.activeConversationIds(org, user)).containsExactly(active);
        assertThat(access.activeConversationIds(other, user)).containsExactly(foreign);
        assertThat(access.isParticipant(org, user, active)).isTrue();
        for (var id : List.of(ended, closed, foreign, unrelated, missing)) {
            assertThat(access.isParticipant(org, user, id)).isFalse();
        }
        tx.executeWithoutResult(t -> {
            scope.enter(org);
            assertThat(lock.lock(org, active))
                    .contains(new LockedConversation(active.value(), ConversationKind.GROUP, 0, 1));
            for (var id : List.of(closed, foreign, missing))
                assertThat(lock.lock(org, id)).isEmpty();
        });
    }

    @Test
    void capAppliesOnlyToTheList() {
        var oldest = rows.direct(org, user, 0);
        rows.bulkGroups(org, user, 10000);
        assertThat(access.activeConversationIds(org, user)).hasSize(10000).doesNotContain(oldest);
        assertThat(access.isParticipant(org, user, oldest)).isTrue();
    }

    @Test
    void cannotSwitchInsideCallerTransaction() {
        assertThatIllegalStateException()
                .isThrownBy(() -> tx.executeWithoutResult(t -> {
                    scope.enter(org);
                    access.activeConversationIds(other, user);
                }))
                .withMessage("One organization per chat transaction");
    }
}
