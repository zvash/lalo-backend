package com.lalo.search.internal.rebuild;

import com.lalo.chat.ExportedMessage;
import com.lalo.chat.MessageExport;
import com.lalo.organizations.MemberDirectory;
import com.lalo.search.internal.SearchProperties;
import com.lalo.search.internal.index.IndexKind;
import com.lalo.search.internal.index.IndexWrite;
import com.lalo.search.internal.index.SearchIndex;
import com.lalo.search.internal.store.IndexStateRepository;
import com.lalo.shared.OrgId;
import com.lalo.shared.UserId;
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

    /** Visit every ACTIVE organization after the cursor. */
    void organizations(@Nullable OrgId cursor, Consumer<OrgId> visitor) {
        var after = cursor;
        List<OrgId> page;
        do {
            page = directory.organizations(after, ORGANIZATIONS);
            for (var org : page) visitor.accept(org);
            if (!page.isEmpty()) after = page.getLast();
        } while (page.size() == ORGANIZATIONS);
    }

    /** Draw the version before the read: a higher version then never holds older data (Q3). */
    public void member(OrgId org, UserId user, List<Integer> versions) {
        long version = states.nextDocumentVersion();
        var change = directory
                .findActive(org, user)
                .map(member -> IndexWrite.put(org, member, version))
                .orElseGet(() -> IndexWrite.remove(org, user, version));
        index.write(IndexKind.MEMBERS, versions, List.of(change));
        if (change.document() != null) checkOrganization(org, IndexKind.MEMBERS, versions);
    }

    /** Returns the users that it wrote. */
    Set<UserId> members(OrgId org, List<Integer> versions, Runnable heartbeat) {
        long version = states.nextDocumentVersion();
        var written = new HashSet<UserId>();
        directory
                .streamMembers(org)
                .map(member -> {
                    written.add(member.userId());
                    return IndexWrite.put(org, member, version);
                })
                .gather(Gatherers.windowFixed(batchSize))
                .forEachOrdered(batch -> {
                    index.write(IndexKind.MEMBERS, versions, batch);
                    checkOrganization(org, IndexKind.MEMBERS, versions);
                    heartbeat.run();
                });
        return written;
    }

    void messages(OrgId org, @Nullable Instant from, @Nullable Instant to, List<Integer> versions, Runnable heartbeat) {
        // Include tombstones on resume, even when the previous worker stopped after a bulk write.
        messages.stream(org, from, to).gather(Gatherers.windowFixed(batchSize)).forEachOrdered(batch -> {
            writeMessages(org, versions, batch);
            heartbeat.run();
        });
    }

    /** Live and bulk writes share the same check. A slow write can outlive an engine delete marker. */
    public void writeMessages(OrgId org, List<Integer> versions, List<ExportedMessage> batch) {
        if (!directory.isActiveOrganization(org)) return;
        // A buffered page can already be stale. Never send text we know has been deleted.
        var candidates = batch.stream().filter(message -> !message.deleted()).toList();
        var deleted = new HashMap<UUID, ExportedMessage>();
        for (var tombstone : messages.deleted(org, candidates)) deleted.put(tombstone.id(), tombstone);
        var changes = batch.stream()
                .map(message -> IndexWrite.of(org, deleted.getOrDefault(message.id(), message)))
                .toList();
        index.write(IndexKind.MESSAGES, versions, changes);
        var live = candidates.stream()
                .filter(message -> !deleted.containsKey(message.id()))
                .toList();
        if (!live.isEmpty()) {
            var removed = messages.deleted(org, live);
            if (!removed.isEmpty())
                index.write(
                        IndexKind.MESSAGES,
                        versions,
                        removed.stream()
                                .map(message -> IndexWrite.of(org, message))
                                .toList());
            checkOrganization(org, IndexKind.MESSAGES, versions);
        }
    }

    /** A purge might have finished after the source read but before this write. */
    private void checkOrganization(OrgId org, IndexKind kind, List<Integer> versions) {
        if (!directory.isActiveOrganization(org)) index.purge(kind, versions, org);
    }
}
