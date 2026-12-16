package com.lalo.chat.internal.conversation;

import com.lalo.chat.events.*;
import com.lalo.chat.internal.ChatErrorCode;
import com.lalo.chat.internal.store.*;
import com.lalo.organizations.MemberDirectory;
import com.lalo.shared.*;
import java.util.List;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;

@Service
public class DirectConversationService {
    public record Opened(boolean created, ConversationView conversation) {}

    private final ConversationPeople people;
    private final OrgScope scope;
    private final ChatWriteAccess writeAccess;
    private final ConversationRepository conversations;
    private final ConversationMemberRepository members;
    private final MemberDirectory directory;
    private final UuidV7 ids;
    private final ApplicationEventPublisher events;

    DirectConversationService(
            ConversationPeople people,
            OrgScope scope,
            ChatWriteAccess writeAccess,
            ConversationRepository conversations,
            ConversationMemberRepository members,
            MemberDirectory directory,
            UuidV7 ids,
            ApplicationEventPublisher events) {
        this.people = people;
        this.scope = scope;
        this.writeAccess = writeAccess;
        this.conversations = conversations;
        this.members = members;
        this.directory = directory;
        this.ids = ids;
        this.events = events;
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Opened openDirect(OrgId org, UserId caller, UserId other) {
        scope.enter(org);
        if (caller.equals(other))
            throw ApiException.validation(List.of(new FieldViolation("userId", "SELF", "Choose another person.")));
        writeAccess.lockAndCheck(org, caller);
        var existing = conversations.findDirect(org, caller, other);
        if (existing.isPresent()) return opened(org, false, existing.get());
        if (!directory.isActiveMember(org, other)) throw new ApiException(ChatErrorCode.NOT_ACTIVE_MEMBERS);
        var id = new ConversationId(ids.generateId());
        if (conversations.insertDirect(org, id, caller, other)) {
            members.insertDirectPair(org, id, caller, other);
            var view = conversations.view(org, id, caller).orElseThrow();
            events.publishEvent(new ConversationCreated(
                    id,
                    org,
                    ConversationKind.DIRECT,
                    null,
                    caller,
                    members.activeIds(org, id),
                    null,
                    view.createdAt()));
            return opened(org, true, view);
        }
        return opened(
                org,
                false,
                Visibility.orNotFound(
                        conversations.findDirect(org, caller, other), ChatErrorCode.CONVERSATION_NOT_FOUND));
    }

    private Opened opened(OrgId org, boolean created, ConversationView view) {
        return new Opened(created, people.attach(org, view));
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public ConversationView get(OrgId org, UserId caller, ConversationId id) {
        scope.enter(org);
        return people.attach(
                org, Visibility.orNotFound(conversations.view(org, id, caller), ChatErrorCode.CONVERSATION_NOT_FOUND));
    }
}
