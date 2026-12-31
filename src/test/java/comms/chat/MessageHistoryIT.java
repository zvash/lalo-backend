package comms.chat;

import static comms.identity.spi.MembershipStatus.ACTIVE;
import static comms.identity.spi.OrganizationRole.*;
import static fixture.chat.ChatRequests.path;
import static org.assertj.core.api.Assertions.assertThat;

import comms.shared.ConversationId;
import fixture.chat.ChatRequests;
import fixture.chat.ChatRows;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.stream.LongStream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import tools.jackson.databind.JsonNode;

class MessageHistoryIT extends SendFixture {
    @Test
    @DisplayName("CHT-08: the first page has the newest messages from new to old")
    void newestFirstByDefault() {
        seedHistory();
        var page = history(b, "");
        assertThat(sequences(page)).containsExactlyElementsOf(descending(120, 71));
        assertThat(page.get("hasMore").asBoolean()).isTrue();
        var maxPage = history(b, "?limit=100");
        assertThat(sequences(maxPage)).containsExactlyElementsOf(descending(120, 21));
        assertThat(maxPage.get("hasMore").asBoolean()).isTrue();
    }

    @Test
    @DisplayName("CHT-08: beforeSeq pages back to the first message")
    void pageBackward() {
        seedHistory();
        var before = 121L;
        var all = new ArrayList<Long>();
        for (int i = 0; i < 3; i++) {
            var page = history(b, "?beforeSeq=" + before);
            var seqs = sequences(page);
            assertThat(seqs).hasSize(i < 2 ? 50 : 20);
            assertThat(page.get("hasMore").asBoolean()).isEqualTo(i < 2);
            all.addAll(seqs);
            before = seqs.getLast();
        }
        assertThat(all).containsExactlyElementsOf(descending(120, 1));
        assertPage(b, "?beforeSeq=1", false);
    }

    @Test
    @DisplayName("CHT-09: afterSeq returns the messages after a sequence number")
    void pageForward() {
        var first = body(send(dm, key), 201);
        var second = body(send(dm, UUID.randomUUID()), 201);
        var before = snapshot(dm);
        assertThat(history(b, "?afterSeq=0").withArray("items")).containsExactly(first, second);
        assertPage(b, "?afterSeq=0&limit=1", true, 1L);
        assertPage(b, "?afterSeq=1&limit=1", false, 2L);
        assertPage(b, "?afterSeq=2", false);
        assertPage(b, "?afterSeq=" + Long.MAX_VALUE, false);
        assertThat(snapshot(dm)).isEqualTo(before);
    }

    @Test
    @DisplayName("CHT-09: afterSeq and beforeSeq fill one gap")
    void pageBoundedGap() {
        seedHistory();
        assertPage(b, "?afterSeq=58&beforeSeq=64&limit=2", true, 59L, 60L);
        assertPage(b, "?afterSeq=60&beforeSeq=64&limit=2", true, 61L, 62L);
        assertPage(b, "?afterSeq=62&beforeSeq=64&limit=2", false, 63L);
        assertPage(b, "?afterSeq=63&beforeSeq=64", false);
        assertPage(b, "?afterSeq=64&beforeSeq=64", false);
        assertPage(b, "?afterSeq=65&beforeSeq=64", false);
        assertPage(b, "?afterSeq=118&beforeSeq=" + Long.MAX_VALUE, false, 119L, 120L);
        assertPage(b, "?beforeSeq=" + Long.MAX_VALUE + "&limit=1", true, 120L);
    }

    @ParameterizedTest
    @CsvSource({
        "limit=0,limit,MIN",
        "limit=101,limit,MAX",
        "beforeSeq=0,beforeSeq,MIN",
        "afterSeq=-1,afterSeq,MIN",
        "beforeSeq=bad,beforeSeq,INVALID_FORMAT",
        "afterSeq=9223372036854775808,afterSeq,INVALID_FORMAT",
        "limit=bad,limit,INVALID_FORMAT"
    })
    void validation(String query, String field, String reason) {
        var error =
                problem(b.get(url(dm) + "?" + query), 400, "VALIDATION_FAILED").at("/errors/0");
        assertThat(error.path("field").asString()).isEqualTo(field);
        assertThat(error.path("reason").asString()).isEqualTo(reason);
    }

    @Test
    void visibleEmptyDm() {
        assertThat(history(b, "")).isEqualTo(JSON.readTree("{\"items\":[],\"hasMore\":false,\"people\":[]}"));
    }

    @Test
    @DisplayName("CHT-12: the remaining participant reads the DM after the other person left")
    void historyAfterPeerLeaves() {
        body(send(dm, key), 201);
        body(send(dm, UUID.randomUUID()), 201);
        assertPage(a, "?limit=1", true, 2L);
        assertThat(a.client
                        .post()
                        .uri("/v1/workspaces/" + org.value() + "/leave")
                        .headers(h -> h.setBearerAuth(a.token))
                        .retrieve()
                        .toBodilessEntity()
                        .getStatusCode()
                        .value())
                .isEqualTo(204);
        assertPage(b, "", false, 2L, 1L);
        problem(a.get(url(dm) + "?beforeSeq=2"), 403, "NOT_A_MEMBER");
    }

    @Test
    @DisplayName("NFR-10: non-participants get the same 404 as for a missing conversation")
    void missingAndHiddenLookTheSame() {
        body(send(dm, key), 201);
        var member = new ChatRequests(port);
        rows.put(org, member.user, MEMBER, ACTIVE);
        for (var caller : List.of(member, admin)) {
            assertHidden(caller, url(dm));
        }
        rows.put(b.workspace, a.user, OWNER, ACTIVE);
        var foreignPath = path(b.workspace);
        assertThat(problem(a.get(foreignPath + dm + "/messages"), 404, "CONVERSATION_NOT_FOUND"))
                .isEqualTo(
                        problem(a.get(foreignPath + UUID.randomUUID() + "/messages"), 404, "CONVERSATION_NOT_FOUND"));
    }

    @Test
    void rechecksParticipationAndConversationStatusOnEachPage() {
        var group = group();
        body(send(group, key), 201);
        var pageUrl = url(group);
        assertThat(sequences(body(a.get(pageUrl), 200))).containsExactly(1L);
        owner.sql("""
                update chat.conversation_member
                set status='ENDED', ended_at=now(), end_reason='REMOVED_BY_CREATOR', ended_by=?
                where conversation_id=? and user_id=?
                """).params(b.user.value(), group, a.user.value()).update();
        owner.sql("update chat.conversation set member_count=1 where id=?")
                .param(group)
                .update();
        assertHidden(a, pageUrl + "?beforeSeq=1");
        assertThat(sequences(body(b.get(pageUrl), 200))).containsExactly(1L);
        owner.sql("""
                update chat.conversation_member
                set status='ENDED', ended_at=now(), end_reason='LEFT', ended_by=user_id
                where conversation_id=? and user_id=?
                """).params(group, b.user.value()).update();
        owner.sql("update chat.conversation set status='CLOSED', closed_at=now(), member_count=0 where id=?")
                .param(group)
                .update();
        assertHidden(b, pageUrl);
    }

    private void assertHidden(ChatRequests caller, String requestUrl) {
        assertThat(problem(caller.get(requestUrl), 404, "CONVERSATION_NOT_FOUND"))
                .isEqualTo(problem(caller.get(url(UUID.randomUUID())), 404, "CONVERSATION_NOT_FOUND"));
    }

    private void seedHistory() {
        new ChatRows(db).messages(org, new ConversationId(dm), a.user, 120);
    }

    private String url(UUID id) {
        return path(org) + id + "/messages";
    }

    private JsonNode history(ChatRequests caller, String query) {
        var page = body(caller.get(url(dm) + query), 200);
        assertThat(page.propertyNames()).containsExactlyInAnyOrder("items", "hasMore", "people");
        return page;
    }

    private void assertPage(ChatRequests caller, String query, boolean hasMore, Long... expected) {
        var page = history(caller, query);
        assertThat(sequences(page)).containsExactly(expected);
        assertThat(page.get("hasMore").asBoolean()).isEqualTo(hasMore);
    }

    private static List<Long> sequences(JsonNode page) {
        var seqs = new ArrayList<Long>();
        for (var item : page.withArray("items")) {
            seqs.add(item.get("seq").asLong());
        }
        return seqs;
    }

    private static List<Long> descending(long first, long last) {
        return LongStream.iterate(first, n -> n >= last, n -> n - 1).boxed().toList();
    }
}
