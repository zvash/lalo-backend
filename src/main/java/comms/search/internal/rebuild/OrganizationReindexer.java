package comms.search.internal.rebuild;

import comms.chat.ExportedMessage;
import comms.chat.MessageExport;
import comms.organizations.MemberDirectory;
import comms.search.internal.SearchProperties;
import comms.search.internal.index.IndexKind;
import comms.search.internal.index.IndexWrite;
import comms.search.internal.index.SearchIndex;
import comms.search.internal.store.IndexStateRepository;
import comms.shared.UserId;
import comms.shared.WorkspaceId;
import java.time.Instant;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.stream.Gatherers;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

/** Reads the current state from PostgreSQL and writes it to the given index versions. */
@Component
public class OrganizationReindexer {
    private static final int ORGANIZATIONS = 100;

    private final MemberDirectory directory;
    private final MessageExport messages;
    private final IndexStateRepository states;
    private final SearchIndex index;
    private final int batchSize;

    OrganizationReindexer(
            MemberDirectory directory,
            MessageExport messages,
            IndexStateRepository states,
            SearchIndex index,
            SearchProperties settings) {
        this.directory = directory;
        this.messages = messages;
        this.states = states;
        this.index = index;
        this.batchSize = settings.batchSize();
    }

    /** Visit every ACTIVE workspace after the cursor. */
    void organizations(@Nullable WorkspaceId cursor, Consumer<WorkspaceId> visitor) {
        var after = cursor;
        List<WorkspaceId> page;
        do {
            page = directory.workspaces(after, ORGANIZATIONS);
            for (var workspace : page) visitor.accept(workspace);
            if (!page.isEmpty()) after = page.getLast();
        } while (page.size() == ORGANIZATIONS);
    }

    /** Draw the version before the read: a higher version then never holds older data (Q3). */
    public void member(WorkspaceId workspace, UserId user, List<Integer> versions) {
        long version = states.nextDocumentVersion();
        var change = directory
                .findActive(workspace, user)
                .map(member -> IndexWrite.put(workspace, member, version))
                .orElseGet(() -> IndexWrite.remove(workspace, user, version));
        index.write(IndexKind.MEMBERS, versions, List.of(change));
        if (change.document() != null) checkOrganization(workspace, IndexKind.MEMBERS, versions);
    }

    /** Returns the users that it wrote. */
    Set<UserId> members(WorkspaceId workspace, List<Integer> versions, Runnable heartbeat) {
        long version = states.nextDocumentVersion();
        var written = new HashSet<UserId>();
        directory
                .streamMembers(workspace)
                .map(member -> {
                    written.add(member.userId());
                    return IndexWrite.put(workspace, member, version);
                })
                .gather(Gatherers.windowFixed(batchSize))
                .forEachOrdered(batch -> {
                    index.write(IndexKind.MEMBERS, versions, batch);
                    checkOrganization(workspace, IndexKind.MEMBERS, versions);
                    heartbeat.run();
                });
        return written;
    }

    void messages(
            WorkspaceId workspace,
            @Nullable Instant from,
            @Nullable Instant to,
            List<Integer> versions,
            Runnable heartbeat) {
        // Include tombstones on resume, even when the previous worker stopped after a bulk write.
        messages.stream(workspace, from, to)
                .gather(Gatherers.windowFixed(batchSize))
                .forEachOrdered(batch -> {
                    writeMessages(workspace, versions, batch);
                    heartbeat.run();
                });
    }

    /** Live and bulk writes share the same check. A slow write can outlive an engine delete marker. */
    public void writeMessages(WorkspaceId workspace, List<Integer> versions, List<ExportedMessage> batch) {
        if (!directory.isActiveWorkspace(workspace)) return;
        // A buffered page can already be stale. Never send text we know has been deleted.
        var candidates = batch.stream().filter(message -> !message.deleted()).toList();
        var deleted = new HashMap<UUID, ExportedMessage>();
        for (var tombstone : messages.deleted(workspace, candidates)) deleted.put(tombstone.id(), tombstone);
        var changes = batch.stream()
                .map(message -> IndexWrite.of(workspace, deleted.getOrDefault(message.id(), message)))
                .toList();
        index.write(IndexKind.MESSAGES, versions, changes);
        var live = candidates.stream()
                .filter(message -> !deleted.containsKey(message.id()))
                .toList();
        if (!live.isEmpty()) {
            var removed = messages.deleted(workspace, live);
            if (!removed.isEmpty())
                index.write(
                        IndexKind.MESSAGES,
                        versions,
                        removed.stream()
                                .map(message -> IndexWrite.of(workspace, message))
                                .toList());
            checkOrganization(workspace, IndexKind.MESSAGES, versions);
        }
    }

    /** A purge might have finished after the source read but before this write. */
    private void checkOrganization(WorkspaceId workspace, IndexKind kind, List<Integer> versions) {
        if (!directory.isActiveWorkspace(workspace)) index.purge(kind, versions, workspace);
    }
}
