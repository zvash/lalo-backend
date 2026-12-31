package comms.search.internal.indexing;

import comms.chat.MessageExport;
import comms.organizations.MemberDirectory;
import comms.search.internal.index.IndexKind;
import comms.search.internal.index.MissingIndexException;
import comms.search.internal.index.SearchIndex;
import comms.search.internal.rebuild.IndexLifecycle;
import comms.search.internal.rebuild.OrganizationReindexer;
import comms.search.internal.store.IndexStateRepository;
import comms.shared.ConversationId;
import comms.shared.UserId;
import comms.shared.WorkspaceId;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import org.springframework.stereotype.Component;

/** Every event is only a signal. Each call writes the current state from PostgreSQL, so a late, repeated or
 *  concurrent delivery never brings back old names or deleted text (Q2, Q3). */
@Component
class Indexer {
    private final MemberDirectory directory;
    private final MessageExport messages;
    private final IndexStateRepository states;
    private final SearchIndex index;
    private final IndexLifecycle lifecycle;
    private final OrganizationReindexer reindexer;

    Indexer(
            MemberDirectory directory,
            MessageExport messages,
            IndexStateRepository states,
            SearchIndex index,
            IndexLifecycle lifecycle,
            OrganizationReindexer reindexer) {
        this.directory = directory;
        this.messages = messages;
        this.states = states;
        this.index = index;
        this.lifecycle = lifecycle;
        this.reindexer = reindexer;
    }

    void member(WorkspaceId workspace, UserId user) {
        write(IndexKind.MEMBERS, versions -> reindexer.member(workspace, user, versions));
    }

    /** An email belongs to every workspace of the person. */
    void profile(UserId user) {
        for (var workspace : directory.activeWorkspaces(user)) member(workspace, user);
    }

    void message(WorkspaceId workspace, ConversationId conversation, UUID message) {
        // A purged message is gone from PostgreSQL. GroupPurged and OrganizationDeleted remove its document.
        write(IndexKind.MESSAGES, versions -> messages.find(workspace, conversation, message)
                .ifPresent(stored -> reindexer.writeMessages(workspace, versions, List.of(stored))));
    }

    void purge(WorkspaceId workspace) {
        for (var kind : IndexKind.values()) write(kind, versions -> index.purge(kind, versions, workspace));
    }

    /** Read the row for every event: it says whether a rebuild needs the write too (TRD 11.4). */
    private void write(IndexKind kind, Consumer<List<Integer>> change) {
        try {
            change.accept(states.find(kind).writeVersions());
        } catch (MissingIndexException missing) {
            // A new or wiped cluster. Create the published version once, then let a second failure propagate.
            lifecycle.ensure(kind);
            change.accept(states.find(kind).writeVersions());
        }
    }
}
