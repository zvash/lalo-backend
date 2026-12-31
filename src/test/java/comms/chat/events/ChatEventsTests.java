package comms.chat.events;

import static org.assertj.core.api.Assertions.*;

import comms.shared.ConversationId;
import comms.shared.UserId;
import comms.shared.WorkspaceId;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class ChatEventsTests {
    private final UUID message = UUID.randomUUID();
    private final ConversationId conversation = new ConversationId(UUID.randomUUID());
    private final WorkspaceId org = new WorkspaceId(UUID.randomUUID());
    private final UserId sender = new UserId(UUID.randomUUID());
    private final UserId peer = new UserId(UUID.randomUUID());
    private final Instant now = Instant.now();
    private final String canary = "private canary";

    @Test
    void changeChecks() {
        assertThatNullPointerException()
                .isThrownBy(() -> new MessageEdited(message, conversation, org, 1, 2, List.of(sender), null, now));
        assertThatIllegalArgumentException()
                .isThrownBy(() -> new MessageEdited(message, conversation, org, 0, 2, List.of(sender), canary, now));
        assertThatIllegalArgumentException()
                .isThrownBy(() -> new MessageDeleted(message, conversation, org, 1, 1, List.of(sender), now));
        assertThatNullPointerException()
                .isThrownBy(() -> new MessageDeleted(message, conversation, org, 1, 2, List.of(sender), null));
        assertThatIllegalArgumentException().isThrownBy(() -> new ConversationRead(conversation, org, sender, -1));
        assertThatNullPointerException().isThrownBy(() -> new ConversationRead(conversation, org, null, 0));
    }

    private MessagePosted post(long seq, int version, List<UserId> participants) {
        return new MessagePosted(message, conversation, org, seq, version, sender, participants, canary, now);
    }

    @Test
    void copiesOrderedListsAndRedactsPrivateText() {
        var ids = new ArrayList<>(List.of(peer, sender));
        var posted = post(1, 1, ids);
        var system = new SystemMessage(message, 1, SystemEventType.GROUP_CREATED, sender, List.of(peer), null, now);
        var created = new ConversationCreated(conversation, org, ConversationKind.GROUP, canary, sender, ids, system);
        var edited = new MessageEdited(message, conversation, org, 1, 2, ids, canary, now);
        var deleted = new MessageDeleted(message, conversation, org, 1, 3, ids, now);
        assertThat(edited.toString()).doesNotContain(canary);
        ids.clear();
        for (var copy : List.of(
                edited.participantIds(), deleted.participantIds(), posted.participantIds(), created.memberIds())) {

            assertThat(copy).containsExactly(peer, sender);
            assertThatThrownBy(copy::clear).isInstanceOf(UnsupportedOperationException.class);
        }
        assertThat(posted.body()).isEqualTo(canary);
        for (var event : List.of(posted, system, created)) {
            assertThat(event.toString()).doesNotContain(canary);
        }
    }

    @Test
    void directHasNoNameOrSystemMessage() {
        var dm = new ConversationCreated(
                conversation, org, ConversationKind.DIRECT, null, sender, List.of(sender, peer), null);
        assertThat(dm.name()).isNull();
        assertThat(dm.systemMessage()).isNull();
    }

    @Test
    void sequencesAndVersionsStartAtOneAndParticipantsIncludeSender() {
        assertThatIllegalArgumentException().isThrownBy(() -> post(0, 1, List.of(sender)));
        assertThatIllegalArgumentException().isThrownBy(() -> post(1, 0, List.of(sender)));
        assertThatIllegalArgumentException().isThrownBy(() -> post(1, 1, List.of(peer)));
        assertThatIllegalArgumentException()
                .isThrownBy(() ->
                        new SystemMessage(message, 0, SystemEventType.MEMBER_LEFT, null, List.of(peer), null, now));
    }

    @Test
    void rejectsMissingFieldsAndNullListEntries() {
        assertThatNullPointerException().isThrownBy(() -> post(1, 1, null));
        assertThatNullPointerException().isThrownBy(() -> post(1, 1, java.util.Arrays.asList(sender, null)));
        assertThatNullPointerException()
                .isThrownBy(
                        () -> new MessagePosted(message, conversation, org, 1, 1, sender, List.of(sender), null, now));
        assertThatNullPointerException()
                .isThrownBy(() ->
                        new ConversationCreated(conversation, org, null, null, sender, List.of(sender, peer), null));
        assertThatNullPointerException()
                .isThrownBy(() -> new SystemMessage(message, 1, null, null, List.of(peer), null, now));
    }

    @Test
    void changes() {
        var ids = new ArrayList<>(List.of(sender, peer));
        var added = new SystemMessage(message, 2, SystemEventType.MEMBERS_ADDED, sender, List.of(peer), null, now);
        var additions = new ArrayList<>(List.of(peer));
        var event = new GroupMembersAdded(conversation, org, sender, additions, ids, added, canary, sender, 3);
        additions.clear();
        assertThat(event.addedUserIds()).containsExactly(peer);
        assertThat(event.toString()).doesNotContain(canary);
        assertThatIllegalArgumentException()
                .isThrownBy(() ->
                        new GroupMembersAdded(conversation, org, sender, List.of(peer), ids, added, canary, sender, 1));
        var renamed = new SystemMessage(message, 3, SystemEventType.GROUP_RENAMED, sender, List.of(), canary, now);
        assertThatIllegalArgumentException()
                .isThrownBy(() -> new GroupUpdated(conversation, org, canary, sender, ids, renamed, 1));
        var update = new GroupUpdated(conversation, org, canary, sender, ids, renamed, 2);
        assertThat(update.toString()).doesNotContain(canary);
        ids.clear();
        assertThat(event.memberIds()).containsExactly(sender, peer);
        assertThatIllegalArgumentException()
                .isThrownBy(() ->
                        new GroupMembersAdded(conversation, org, sender, List.of(peer), ids, added, canary, sender, 2));
        assertThatIllegalArgumentException()
                .isThrownBy(() -> new GroupUpdated(conversation, org, canary, sender, ids, added, 2));
        var left = new SystemMessage(message, 4, SystemEventType.MEMBER_LEFT, sender, List.of(sender), null, now);
        var promoted = new SystemMessage(message, 5, SystemEventType.CREATOR_CHANGED, null, List.of(peer), null, now);
        assertThat(update.memberIds()).containsExactly(sender, peer);
        var messages = new ArrayList<>(List.of(left, promoted));
        var removal = new GroupMembersRemoved(
                conversation,
                org,
                sender,
                List.of(sender),
                GroupRemovalReason.LEFT,
                peer,
                List.of(peer),
                messages,
                canary,
                peer,
                1);
        messages.clear();
        assertThat(removal.toString()).doesNotContain(canary);
        assertThatIllegalArgumentException()
                .isThrownBy(() -> new GroupMembersRemoved(
                        conversation,
                        org,
                        sender,
                        List.of(sender),
                        GroupRemovalReason.LEFT,
                        peer,
                        List.of(peer),
                        removal.systemMessages(),
                        canary,
                        sender,
                        1));
        assertThatIllegalArgumentException()
                .isThrownBy(() -> new GroupMembersRemoved(
                        conversation,
                        org,
                        sender,
                        List.of(sender),
                        GroupRemovalReason.LEFT,
                        null,
                        List.of(),
                        List.of(left),
                        canary,
                        peer,
                        0));
        assertThatIllegalArgumentException()
                .isThrownBy(() -> new GroupMembersRemoved(
                        conversation,
                        org,
                        sender,
                        List.of(sender),
                        GroupRemovalReason.LEFT,
                        null,
                        List.of(),
                        List.of(left),
                        canary,
                        null,
                        1));
        assertThatIllegalArgumentException()
                .isThrownBy(() -> new GroupMembersRemoved(
                        conversation,
                        org,
                        sender,
                        List.of(sender),
                        GroupRemovalReason.LEFT,
                        null,
                        List.of(peer),
                        List.of(left),
                        canary,
                        null,
                        0));
        assertThat(removal.systemMessages()).containsExactly(left, promoted);
        for (var invalid : List.of(List.of(left), List.of(added, promoted), List.of(left, left)))
            assertThatIllegalArgumentException()
                    .isThrownBy(() -> new GroupMembersRemoved(
                            conversation,
                            org,
                            sender,
                            List.of(sender),
                            GroupRemovalReason.LEFT,
                            peer,
                            List.of(peer),
                            invalid,
                            canary,
                            peer,
                            1));
        assertThatIllegalArgumentException()
                .isThrownBy(() ->
                        new ConversationCreated(conversation, org, ConversationKind.GROUP, canary, sender, ids, null));
        assertThatIllegalArgumentException()
                .isThrownBy(() ->
                        new ConversationCreated(conversation, org, ConversationKind.DIRECT, canary, sender, ids, null));
    }
}
