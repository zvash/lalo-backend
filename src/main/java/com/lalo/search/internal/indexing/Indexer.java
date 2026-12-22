package com.lalo.search.internal.indexing;

import com.lalo.chat.MessageExport;
import com.lalo.organizations.MemberDirectory;
import com.lalo.search.internal.index.IndexKind;
import com.lalo.search.internal.index.IndexWrite;
import com.lalo.search.internal.index.MissingIndexException;
import com.lalo.search.internal.index.SearchIndex;
import com.lalo.search.internal.rebuild.IndexLifecycle;
import com.lalo.search.internal.rebuild.OrganizationReindexer;
import com.lalo.search.internal.store.IndexStateRepository;
import com.lalo.shared.ConversationId;
import com.lalo.shared.OrgId;
import com.lalo.shared.UserId;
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

    void member(OrgId org, UserId user) {
        write(IndexKind.MEMBERS, versions -> reindexer.member(org, user, versions));
    }

    /** An email belongs to every organization of the person. */
    void profile(UserId user) {
        for (var org : directory.activeOrganizations(user)) member(org, user);
    }

    void message(OrgId org, ConversationId conversation, UUID message) {
        // A purged message is gone from PostgreSQL. GroupPurged and OrganizationDeleted remove its document.
        write(IndexKind.MESSAGES, versions -> messages.find(org, conversation, message)
                .ifPresent(stored -> index.write(IndexKind.MESSAGES, versions, List.of(IndexWrite.of(org, stored)))));
    }

    void purge(OrgId org) {
        for (var kind : IndexKind.values()) write(kind, versions -> index.purge(kind, versions, org));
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
