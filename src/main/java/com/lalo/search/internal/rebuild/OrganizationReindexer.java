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
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Consumer;
import java.util.stream.Gatherers;
import java.util.stream.Stream;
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
    }

    /** Returns the users that it wrote. */
    Set<UserId> members(OrgId org, List<Integer> versions, Runnable heartbeat) {
        long version = states.nextDocumentVersion();
        var written = new HashSet<UserId>();
        write(
                IndexKind.MEMBERS,
                versions,
                directory.streamMembers(org).map(member -> {
                    written.add(member.userId());
                    return IndexWrite.put(org, member, version);
                }),
                heartbeat);
        return written;
    }

    /** {@code withDeleted} also sends deletes for deleted messages. A new index does not need them. */
    void messages(
            OrgId org,
            @Nullable Instant from,
            @Nullable Instant to,
            boolean withDeleted,
            List<Integer> versions,
            Runnable heartbeat) {
        Stream<ExportedMessage> stored = messages.stream(org, from, to);
        write(
                IndexKind.MESSAGES,
                versions,
                (withDeleted ? stored : stored.filter(message -> !message.deleted()))
                        .map(message -> IndexWrite.of(org, message)),
                heartbeat);
    }

    /** Never call iterator() here: on these nested streams it would load the whole organization into memory. */
    private void write(IndexKind kind, List<Integer> versions, Stream<IndexWrite> changes, Runnable heartbeat) {
        changes.gather(Gatherers.windowFixed(batchSize)).forEachOrdered(batch -> {
            index.write(kind, versions, batch);
            heartbeat.run();
        });
    }
}
