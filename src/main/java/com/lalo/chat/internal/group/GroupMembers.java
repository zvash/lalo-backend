package com.lalo.chat.internal.group;

import static com.lalo.chat.events.SystemEventType.*;
import static com.lalo.chat.internal.ChatErrorCode.*;

import com.lalo.chat.events.ConversationKind;
import com.lalo.chat.internal.conversation.Person;
import com.lalo.chat.internal.message.HistoryPeople;
import com.lalo.chat.internal.store.ConversationMemberRepository;
import com.lalo.chat.internal.store.ConversationRepository;
import com.lalo.chat.internal.store.OrgScope;
import com.lalo.shared.ApiException;
import com.lalo.shared.ConversationId;
import com.lalo.shared.CursorCodec;
import com.lalo.shared.CursorPage;
import com.lalo.shared.CursorQuery;
import com.lalo.shared.FieldViolation;
import com.lalo.shared.OrgId;
import com.lalo.shared.UserId;
import com.lalo.shared.Visibility;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;

@Service
public class GroupMembers {
    private final OrgScope scope;
    private final ConversationRepository conversations;
    private final ConversationMemberRepository members;
    private final HistoryPeople people;
    private final CursorCodec codec;

    GroupMembers(
            OrgScope scope,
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

    public record Position(int version, String sort, UUID orgId, UUID conversationId, UUID userId) {
        public Position {
            if (version != 1 || !"userIdAsc".equals(sort) || userId == null) throw new IllegalArgumentException();
        }
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public boolean isActiveParticipant(OrgId org, UserId caller, ConversationId id) {
        scope.enter(org);
        return conversations
                .view(org, id, caller)
                .filter(v -> v.kind() == ConversationKind.GROUP)
                .isPresent();
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public CursorPage<Entry> page(OrgId org, UserId caller, ConversationId id, CursorQuery query) {
        scope.enter(org);
        var view = Visibility.orNotFound(conversations.view(org, id, caller), CONVERSATION_NOT_FOUND);
        if (view.kind() != ConversationKind.GROUP) throw new ApiException(NOT_A_GROUP);
        var pos = query.cursor() == null ? null : codec.decode(query.cursor(), Position.class);
        if (pos != null && (!org.value().equals(pos.orgId()) || !id.value().equals(pos.conversationId())))
            throw ApiException.validation(
                    List.of(new FieldViolation("cursor", "INVALID_FORMAT", "Use a cursor for this group.")));
        int limit = query.limitOrDefault();
        var rows = members.memberPage(org, id, pos == null ? null : pos.userId(), limit + 1);
        var current = members.currentMembers(org, rows);
        var profiles = people.resolve(
                        org,
                        rows.stream()
                                .limit(limit)
                                .map(row -> new UserId(row.userId()))
                                .filter(current::contains)
                                .toList())
                .iterator();
        return CursorPage.fromLookahead(
                rows,
                limit,
                row -> new Position(1, "userIdAsc", org.value(), id.value(), row.userId()),
                row -> new Entry(
                        current.contains(new UserId(row.userId()))
                                ? profiles.next()
                                : new Person(new UserId(row.userId()), null, null, Person.Status.REMOVED),
                        GroupRole.valueOf(row.role()),
                        row.joinedAt()),
                codec);
    }
}
