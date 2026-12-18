package com.lalo.chat.internal.group;

import static com.lalo.chat.events.SystemEventType.*;
import static com.lalo.chat.internal.ChatErrorCode.*;

import com.lalo.chat.events.*;
import com.lalo.chat.internal.conversation.*;
import com.lalo.chat.internal.store.*;
import com.lalo.shared.*;
import java.util.*;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;

@org.springframework.boot.context.properties.EnableConfigurationProperties(GroupLimits.class)
@Service
public class GroupService {
    private final OrgScope scope;
    private final ChatWriteAccess writeAccess;
    private final ConversationRepository conversations;
    private final ConversationMemberRepository members;
    private final MessageRepository messages;
    private final Admission admission;
    private final GroupLimits limits;
    private final GroupChangeMetrics metrics;
    private final UuidV7 ids;
    private final ApplicationEventPublisher events;

    GroupService(
            OrgScope scope,
            ChatWriteAccess writeAccess,
            ConversationRepository conversations,
            ConversationMemberRepository members,
            MessageRepository messages,
            Admission admission,
            GroupLimits limits,
            GroupChangeMetrics metrics,
            UuidV7 ids,
            ApplicationEventPublisher events) {
        this.scope = scope;
        this.writeAccess = writeAccess;
        this.conversations = conversations;
        this.members = members;
        this.messages = messages;
        this.admission = admission;
        this.limits = limits;
        this.metrics = metrics;
        this.ids = ids;
        this.events = events;
    }

    private ApiException full() {
        return new ApiException(
                GROUP_FULL, "A group can have up to " + limits.maxMembers() + " members.", Map.of(), null);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public ConversationView create(OrgId org, UserId creator, String name, List<UserId> memberIds) {
        scope.enter(org);
        metrics.track("create");
        if (memberIds.size() >= limits.maxMembers()) throw full();
        writeAccess.lockAndCheck(org, creator);
        admission.check(org, "memberIds", memberIds);
        var id = new ConversationId(ids.generateId());
        var at = conversations.insertGroup(org, id, creator, name, memberIds.size() + 1);
        members.insertGroup(org, id, creator, memberIds, at);
        var all = members.activeIds(org, id);
        var others = all.stream().filter(u -> !u.equals(creator)).toList();
        var system = messages.insertSystem(
                org, id, ids.generateId(), 1, at, new SystemEvent(GROUP_CREATED, creator, others, null));
        events.publishEvent(new ConversationCreated(
                id, org, ConversationKind.GROUP, name, creator, admission.eligible(org, all), system, at));
        return conversations.view(org, id, creator).orElseThrow();
    }
}
