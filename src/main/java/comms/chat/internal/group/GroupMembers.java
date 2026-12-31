package comms.chat.internal.group;

import static comms.chat.events.SystemEventType.*;
import static comms.chat.internal.ChatErrorCode.*;

import comms.chat.events.ConversationKind;
import comms.chat.internal.conversation.Person;
import comms.chat.internal.message.HistoryPeople;
import comms.chat.internal.store.ConversationMemberRepository;
import comms.chat.internal.store.ConversationRepository;
import comms.chat.internal.store.WorkspaceScope;
import comms.shared.ApiException;
import comms.shared.ConversationId;
import comms.shared.CursorCodec;
import comms.shared.CursorPage;
import comms.shared.CursorQuery;
import comms.shared.FieldViolation;
import comms.shared.UserId;
import comms.shared.Visibility;
import comms.shared.WorkspaceId;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;

@Service
public class GroupMembers {
    private final WorkspaceScope scope;
    private final ConversationRepository conversations;
    private final ConversationMemberRepository members;
    private final HistoryPeople people;
    private final CursorCodec codec;

    GroupMembers(
            WorkspaceScope scope,
            ConversationRepository conversations,
            ConversationMemberRepository members,
            HistoryPeople people,
            CursorCodec codec) {
        this.scope = scope;
        this.conversations = conversations;
        this.members = members;
        this.people = people;
        this.codec = codec;
    }

    public record Entry(Person person, GroupRole role, Instant joinedAt) {}

    public record Position(int version, String sort, UUID workspaceId, UUID conversationId, UUID userId) {
        public Position {
            if (version != 1 || !"userIdAsc".equals(sort) || userId == null) throw new IllegalArgumentException();
        }
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public boolean isActiveParticipant(WorkspaceId workspace, UserId caller, ConversationId id) {
        scope.enter(workspace);
        return conversations
                .view(workspace, id, caller)
                .filter(v -> v.kind() == ConversationKind.GROUP)
                .isPresent();
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public CursorPage<Entry> page(WorkspaceId workspace, UserId caller, ConversationId id, CursorQuery query) {
        scope.enter(workspace);
        var view = Visibility.orNotFound(conversations.view(workspace, id, caller), CONVERSATION_NOT_FOUND);
        if (view.kind() != ConversationKind.GROUP) throw new ApiException(NOT_A_GROUP);
        var pos = query.cursor() == null ? null : codec.decode(query.cursor(), Position.class);
        if (pos != null
                && (!workspace.value().equals(pos.workspaceId()) || !id.value().equals(pos.conversationId())))
            throw ApiException.validation(
                    List.of(new FieldViolation("cursor", "INVALID_FORMAT", "Use a cursor for this group.")));
        int limit = query.limitOrDefault();
        var rows = members.memberPage(workspace, id, pos == null ? null : pos.userId(), limit + 1);
        var current = members.currentMembers(workspace, rows);
        var profiles = people.resolve(
                        workspace,
                        rows.stream()
                                .limit(limit)
                                .map(row -> new UserId(row.userId()))
                                .filter(current::contains)
                                .toList())
                .iterator();
        return CursorPage.fromLookahead(
                rows,
                limit,
                row -> new Position(1, "userIdAsc", workspace.value(), id.value(), row.userId()),
                row -> new Entry(
                        current.contains(new UserId(row.userId()))
                                ? profiles.next()
                                : new Person(new UserId(row.userId()), null, null, Person.Status.REMOVED),
                        GroupRole.valueOf(row.role()),
                        row.joinedAt()),
                codec);
    }
}
