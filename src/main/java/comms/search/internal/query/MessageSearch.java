package comms.search.internal.query;

import comms.chat.ConversationAccess;
import comms.chat.ExportedMessage;
import comms.chat.MessageExport;
import comms.organizations.MemberDirectory;
import comms.shared.UserId;
import comms.shared.WorkspaceId;
import io.micrometer.core.instrument.DistributionSummary;
import io.micrometer.core.instrument.MeterRegistry;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Service;

@Service
public class MessageSearch {
    private final DistributionSummary listSize;

    private final ConversationAccess access;
    private final SearchQueries queries;
    private final MemberDirectory directory;
    private final MessageExport export;
    private final SearchPeople people;
    private final SearchCursors cursors;

    MessageSearch(
            ConversationAccess access,
            SearchQueries queries,
            MemberDirectory directory,
            MessageExport export,
            SearchPeople people,
            SearchCursors cursors,
            MeterRegistry meters) {
        this.access = access;
        this.queries = queries;
        this.directory = directory;
        this.export = export;
        this.people = people;
        this.cursors = cursors;
        // TRD 15.2, TR-10. A histogram so P4 can watch p99 against the ADR-020 review trigger. No tags.
        this.listSize = DistributionSummary.builder("comms.search.access.conversations")
                .description("Conversations in the access filter of one message search")
                .baseUnit("conversations")
                .publishPercentileHistogram()
                .maximumExpectedValue((double) ConversationAccess.MAX_IDS)
                .register(meters);
    }

    public MessageResults search(
            UserId caller, WorkspaceId workspace, MessageCriteria criteria, @Nullable String cursor, int limit) {
        var after = cursor == null
                ? null
                : cursors.message(cursor, workspace, criteria.sort(), criteria.digest()); // 400 before any read
        // TRD 8.9 step 4: the caller's current conversations, newest first, at most 10,000, on every search.
        var visible = access.activeConversationIds(workspace, caller);
        listSize.record(visible.size());
        var scope = new ArrayList<>(visible);
        if (criteria.conversationId() != null) scope.retainAll(List.of(criteria.conversationId()));
        if (criteria.with() != null) {
            var dm = access.directConversationId(workspace, caller, criteria.with());
            if (dm.isEmpty()) return MessageResults.EMPTY;
            scope.retainAll(List.of(dm.get()));
        }
        if (scope.isEmpty()) return MessageResults.EMPTY; // no OpenSearch call
        var senders = new HashSet<UserId>();
        if (criteria.from() != null) senders.add(criteria.from());
        for (var name : criteria.usernames()) {
            // TRD 11.3: active members only. Q9 A: PostgreSQL confirms the index answer.
            var user = queries.memberByUsername(workspace, name).filter(id -> directory.isActiveMember(workspace, id));
            if (user.isEmpty()) return MessageResults.EMPTY; // no message query
            senders.add(user.get());
        }
        if (senders.size() > 1) return MessageResults.EMPTY; // Q5: filters combine with AND
        var page = queries.messages(new MessageQuery(
                workspace,
                scope,
                criteria.text(),
                senders.stream().findFirst().orElse(null),
                criteria.notBefore(),
                criteria.before(),
                criteria.sort(),
                after,
                limit,
                caller));
        // Q8 A: the index can lag a deletion. Drop current tombstones; never return text that was deleted.
        var deleted = export.deleted(workspace, exported(page.hits())).stream()
                .map(ExportedMessage::id)
                .collect(java.util.stream.Collectors.toSet());
        var live = page.hits().stream()
                .filter(hit -> !deleted.contains(hit.messageId()))
                .toList();
        var next = page.more()
                ? cursors.message(
                        workspace,
                        criteria.sort(),
                        criteria.digest(),
                        page.hits().getLast().key())
                : null;
        return new MessageResults(
                live,
                people.resolve(
                        workspace,
                        live.stream().map(MessageHit::senderId).distinct().toList()),
                next);
    }
    // The recheck uses only (conversationId, id). Never pass snippets into Chat.
    private static List<ExportedMessage> exported(List<MessageHit> hits) {
        return hits.stream()
                .map(h -> new ExportedMessage(
                        h.messageId(), h.conversationId(), h.senderId(), h.seq(), 0, null, h.createdAt(), h.editedAt()))
                .toList();
    }
}
