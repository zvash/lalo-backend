package comms.chat.internal.group;

import static comms.chat.events.SystemEventType.*;
import static comms.chat.internal.ChatErrorCode.*;

import comms.chat.events.ConversationCreated;
import comms.chat.events.ConversationKind;
import comms.chat.events.GroupMembersAdded;
import comms.chat.events.GroupMembersRemoved;
import comms.chat.events.GroupRemovalReason;
import comms.chat.events.GroupUpdated;
import comms.chat.events.SystemMessage;
import comms.chat.internal.conversation.ConversationView;
import comms.chat.internal.store.ChatWriteAccess;
import comms.chat.internal.store.ConversationLock;
import comms.chat.internal.store.ConversationMemberRepository;
import comms.chat.internal.store.ConversationRepository;
import comms.chat.internal.store.MessageRepository;
import comms.chat.internal.store.OrgScope;
import comms.shared.ApiException;
import comms.shared.CommonErrorCode;
import comms.shared.ConversationId;
import comms.shared.OrgId;
import comms.shared.UserId;
import comms.shared.UuidV7;
import comms.shared.Visibility;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.*;

@org.springframework.boot.context.properties.EnableConfigurationProperties(GroupLimits.class)
@Service
public class GroupService {
    private final ConversationLock lock;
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
            ConversationLock lock,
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
        this.lock = lock;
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
        events.publishEvent(new ConversationCreated(id, org, ConversationKind.GROUP, name, creator, all, system, at));
        return conversations.view(org, id, creator).orElseThrow();
    }

    private record Access(GroupRole role, int count) {}

    private Access authorize(OrgId org, ConversationId id, UserId caller, GroupAction action) {
        scope.enter(org);
        metrics.track(action.name().toLowerCase(Locale.ROOT));
        var locked = Visibility.orNotFound(lock.lock(org, id), CONVERSATION_NOT_FOUND);
        writeAccess.lockAndCheck(org, caller);
        if (!members.isParticipant(org, caller, id)) throw new ApiException(CONVERSATION_NOT_FOUND);
        var role = members.role(org, id, caller).map(GroupRole::valueOf).orElse(null);
        var decision = GroupPolicy.decide(action, role);
        if (decision == GroupPolicy.Decision.HIDDEN) throw new ApiException(CONVERSATION_NOT_FOUND);
        if (locked.kind() != ConversationKind.GROUP) throw new ApiException(NOT_A_GROUP);
        if (decision != GroupPolicy.Decision.ALLOWED) throw new ApiException(NOT_GROUP_CREATOR);
        return new Access(role, locked.memberCount());
    }

    private SystemMessage system(OrgId org, ConversationId id, ConversationRepository.Change next, SystemEvent event) {
        return messages.insertSystem(org, id, ids.generateId(), next.seq(), next.at(), event);
    }

    public record Added(
            List<UserId> added,
            List<UserId> alreadyMembers,
            int memberCount,
            @org.jspecify.annotations.Nullable Long seq) {}

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Added add(OrgId org, UserId caller, ConversationId id, List<UserId> requested) {
        var access = authorize(org, id, caller, GroupAction.ADD);
        admission.check(org, "userIds", requested);
        var current = members.currentIds(org, id);
        int count = access.count();
        var present = new HashSet<UserId>();
        var removed = new HashSet<UserId>();
        for (var row : members.rowsFor(org, id, requested)) {
            if (row.status().equals("ACTIVE")) {
                var user = new UserId(row.userId());
                if (current.contains(user)) present.add(user);
                else {
                    exit(org, id, user, members.activeRow(org, id, user).orElseThrow(), System.nanoTime());
                    count--;
                }
            } else if ("REMOVED_BY_CREATOR".equals(row.endReason())) removed.add(new UserId(row.userId()));
        }
        if (GroupPolicy.decide(GroupAction.ADD_BACK_REMOVED, access.role()) != GroupPolicy.Decision.ALLOWED)
            Admission.reject("userIds", requested, removed, REMOVED_BY_CREATOR);
        var fresh = requested.stream().filter(u -> !present.contains(u)).toList();
        var already = requested.stream().filter(present::contains).toList();
        if (fresh.isEmpty()) return new Added(fresh, already, access.count(), null);
        if (fresh.size() > limits.maxMembers() - count) throw full();
        var next = conversations.allocateChange(org, id, fresh.size());
        members.admit(org, id, caller, fresh, next);
        var active = members.activeIds(org, id);
        var ordered = active.stream().filter(fresh::contains).toList();
        var message = system(org, id, next, new SystemEvent(MEMBERS_ADDED, caller, ordered, null));
        members.markOwnMessageRead(org, id, caller, next.seq());
        events.publishEvent(new GroupMembersAdded(
                id,
                org,
                caller,
                ordered,
                members.currentIds(org, id),
                message,
                next.name(),
                members.creator(org, id),
                next.memberCount()));
        return new Added(fresh, already, next.memberCount(), next.seq());
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void remove(OrgId org, UserId caller, ConversationId id, UserId target) {
        authorize(org, id, caller, GroupAction.REMOVE);
        if (caller.equals(target)) throw new ApiException(CommonErrorCode.CANNOT_REMOVE_SELF);
        if (members.role(org, id, target).isEmpty()) throw new ApiException(NOT_A_GROUP_MEMBER);
        depart(org, caller, id, target, GroupRemovalReason.REMOVED_BY_CREATOR, false);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void leave(OrgId org, UserId caller, ConversationId id) {
        var access = authorize(org, id, caller, GroupAction.LEAVE);
        depart(org, caller, id, caller, GroupRemovalReason.LEFT, access.role() == GroupRole.CREATOR);
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW, isolation = Isolation.READ_COMMITTED)
    public boolean leaveOrganization(OrgId org, ConversationId id, UserId user) {
        scope.enter(org);
        long start = System.nanoTime();
        var locked = lock.lock(org, id);
        if (locked.isEmpty() || locked.get().kind() != ConversationKind.GROUP) return false;
        writeAccess.lockOrganization(org);
        var row = members.activeRow(org, id, user);
        if (row.isEmpty() || !members.currentMembers(org, List.of(row.get())).isEmpty()) return false;
        exit(org, id, user, row.get(), start);
        return true;
    }

    private void exit(OrgId org, ConversationId id, UserId user, ConversationMemberRepository.Member row, long start) {
        depart(org, null, id, user, GroupRemovalReason.LEFT_ORGANIZATION, "CREATOR".equals(row.role()));
        metrics.track("org-exit", start);
    }

    private void depart(
            OrgId org,
            @org.jspecify.annotations.Nullable UserId caller,
            ConversationId id,
            UserId target,
            GroupRemovalReason reason,
            boolean creatorLeaves) {
        var first = conversations.allocateChange(org, id, -1);
        members.end(org, id, target, caller, reason, first.at());
        boolean removal = reason == GroupRemovalReason.REMOVED_BY_CREATOR;
        var changes = new ArrayList<SystemMessage>();
        changes.add(system(
                org,
                id,
                first,
                new SystemEvent(
                        caller == null ? MEMBER_LEFT_ORGANIZATION : removal ? MEMBER_REMOVED : MEMBER_LEFT,
                        caller,
                        List.of(target),
                        null)));
        if (removal) members.markOwnMessageRead(org, id, caller, first.seq());
        var recipients = members.currentIds(org, id);
        UserId successor = null;
        if (creatorLeaves && first.memberCount() > 0) {
            var candidates = members.candidates(org, id);
            // Until organization cleanup, all remaining rows may be pending exit.
            successor =
                    candidates.stream().filter(recipients::contains).findFirst().orElseGet(candidates::getFirst);
            members.promote(org, id, successor);
            var second = conversations.allocateChange(org, id, 0);
            changes.add(system(org, id, second, new SystemEvent(CREATOR_CHANGED, null, List.of(successor), null)));
        }
        events.publishEvent(new GroupMembersRemoved(
                id,
                org,
                caller,
                List.of(target),
                reason,
                successor,
                recipients,
                changes,
                first.name(),
                first.memberCount() == 0 ? null : members.creator(org, id),
                first.memberCount()));
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public ConversationView rename(OrgId org, UserId caller, ConversationId id, String name) {
        authorize(org, id, caller, GroupAction.RENAME);
        var view = conversations.view(org, id, caller).orElseThrow();
        if (name.equals(view.name())) return view;
        var change = conversations.allocateChange(org, id, 0, name);
        var message = system(org, id, change, new SystemEvent(GROUP_RENAMED, caller, List.of(), name));
        members.markOwnMessageRead(org, id, caller, change.seq());
        events.publishEvent(new GroupUpdated(
                id,
                org,
                change.name(),
                members.creator(org, id),
                members.currentIds(org, id),
                message,
                change.memberCount()));
        return conversations.view(org, id, caller).orElseThrow();
    }
}
