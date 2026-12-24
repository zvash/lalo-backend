package com.lalo.search.internal.query;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import com.lalo.chat.ConversationAccess;
import com.lalo.chat.ExportedMessage;
import com.lalo.chat.MessageExport;
import com.lalo.organizations.MemberDirectory;
import com.lalo.shared.*;
import com.lalo.shared.ConversationId;
import com.lalo.shared.OrgId;
import com.lalo.shared.UserId;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class MessageSearchTests {
    final ConversationAccess access = mock(ConversationAccess.class);
    final MemberDirectory directory = mock(MemberDirectory.class);
    final MessageExport export = mock(MessageExport.class);
    final SearchQueries queries = mock(SearchQueries.class);
    final SimpleMeterRegistry meters = new SimpleMeterRegistry();
    final SearchCursors cursors = new SearchCursors(com.lalo.shared.internal.web.TestCursors.codec());
    final MessageSearch search =
            new MessageSearch(access, queries, directory, export, new SearchPeople(directory), cursors, meters);
    final UserId user = new UserId(UUID.randomUUID());
    final OrgId org = new OrgId(UUID.randomUUID());
    final ConversationId id = new ConversationId(UUID.randomUUID());

    MessageResults run(String text, UserId with, ConversationId filter) {
        return search.search(
                user,
                org,
                MessageCriteria.of(QueryParser.parse(text), null, with, filter, null, null, MessageSort.DATE),
                null,
                5);
    }

    @Test
    @DisplayName("TRD 8.9 SRC-07 Empty scope skips all engine calls")
    void emptyListNeverCallsTheEngine() {
        assertThat(run("from:abc", null, null)).isEqualTo(MessageResults.EMPTY);
        when(access.activeConversationIds(org, user)).thenReturn(List.of(id));
        var outside = new ConversationId(UUID.randomUUID());
        run("from:abc", null, outside);
        run("from:abc", user, null);
        when(access.directConversationId(org, user, user)).thenReturn(Optional.of(outside));
        run("from:abc", user, null);
        verifyNoInteractions(queries);
    }

    @Test
    @DisplayName("TR-10 Size before narrowing")
    void recordsListSize() {
        var outside = new ConversationId(UUID.randomUUID());
        for (int size : List.of(0, 5, 10000)) {
            when(access.activeConversationIds(org, user)).thenReturn(java.util.Collections.nCopies(size, id));
            run("word", null, outside);
        }
        var summary = meters.get("lalo.search.access.conversations").summary();
        assertThat(summary.count()).isEqualTo(3);
        assertThat(summary.totalAmount()).isEqualTo(10005);
    }

    @Test
    void senderChecks() {
        when(access.activeConversationIds(org, user)).thenReturn(List.of(id));
        run("from:abc", null, null);
        when(queries.memberByUsername(org, "abc")).thenReturn(Optional.of(user));
        run("from:abc", null, null);
        when(queries.memberByUsername(org, "def")).thenReturn(Optional.of(new UserId(UUID.randomUUID())));
        when(directory.isActiveMember(eq(org), any())).thenReturn(true);
        run("from:abc from:def", null, null);
        verify(queries, never()).messages(any());
    }

    MessageHit hit(long seq) {
        return new MessageHit(
                UUID.randomUUID(),
                id,
                user,
                seq,
                Instant.EPOCH,
                null,
                List.of(),
                new MessageSortKey(null, 0, id.value(), seq));
    }

    @Test
    void tombstones() {
        when(access.activeConversationIds(org, user)).thenReturn(List.of(id));
        var last = hit(1);
        when(queries.messages(any())).thenReturn(new HitPage<>(List.of(hit(3), hit(2), last), true));
        when(export.deleted(eq(org), anyList()))
                .thenReturn(List.of(new ExportedMessage(last.messageId(), id, user, 1, 2, null, Instant.EPOCH, null)));
        var page = run("word", null, null);
        assertThat(page.items()).hasSize(2).doesNotContain(last);
        assertThat(page.people()).hasSize(1);
        assertThat(page.nextCursor()).isNotNull();
    }
}
