package comms.search.internal.opensearch;

import comms.search.internal.SearchProperties;
import comms.search.internal.index.IndexKind;
import comms.search.internal.index.SearchUnavailableException;
import comms.search.internal.query.HitPage;
import comms.search.internal.query.MemberField;
import comms.search.internal.query.MemberHit;
import comms.search.internal.query.MemberQuery;
import comms.search.internal.query.MemberSortKey;
import comms.search.internal.query.MessageHit;
import comms.search.internal.query.MessageQuery;
import comms.search.internal.query.MessageSort;
import comms.search.internal.query.MessageSortKey;
import comms.search.internal.query.SearchQueries;
import comms.search.internal.query.TextPart;
import comms.shared.ConversationId;
import comms.shared.UserId;
import comms.shared.WorkspaceId;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import org.jspecify.annotations.Nullable;
import org.opensearch.client.json.JsonData;
import org.opensearch.client.opensearch.OpenSearchClient;
import org.opensearch.client.opensearch._types.FieldValue;
import org.opensearch.client.opensearch._types.SortOptions;
import org.opensearch.client.opensearch._types.SortOrder;
import org.opensearch.client.opensearch._types.query_dsl.Operator;
import org.opensearch.client.opensearch._types.query_dsl.Query;
import org.opensearch.client.opensearch.core.SearchRequest;
import org.opensearch.client.opensearch.core.search.Hit;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;

@Component
class OpenSearchQueries implements SearchQueries {
    // TRD 12.7 removes every Cc control from message bodies (except LF and TAB) and from names, and usernames and
    // emails are ASCII patterns without controls. So these marks can only come from the highlighter (F9, Q2).
    static final String START = "\u0002", END = "\u0003";
    private static final List<String> MESSAGE_FIELDS =
            List.of("conversation_id", "sender_id", "seq", "created_at", "edited_at");

    private final EngineGate gate;
    private final OpenSearchClient client;

    OpenSearchQueries(Clock clock, SearchProperties settings, @Qualifier("searchQueries") OpenSearchClient client) {
        this.gate = new EngineGate(clock, settings, EngineGate.Mode.QUERIES); // never pauses indexing (Q11)
        this.client = client;
    }

    @Override
    public HitPage<MessageHit> messages(MessageQuery q) {
        var hits = search(messageRequest(q), MessageSource.class);
        var page = hits.stream()
                .limit(q.limit())
                .map(OpenSearchQueries::messageHit)
                .toList();
        return new HitPage<>(page, hits.size() > q.limit());
    }

    private <T> List<Hit<T>> search(SearchRequest request, Class<T> type) {
        var result = gate.call(() -> client.search(request, type));
        if (result.timedOut() || result.shards().failed() > 0)
            throw new SearchUnavailableException("Incomplete search results");
        return result.hits().hits();
    }

    static SearchRequest messageRequest(MessageQuery q) {
        return SearchRequest.of(s -> {
            s.index(IndexKind.MESSAGES.alias())
                    .routing(q.workspace().value().toString()) // one shard (TRD 11.2)
                    .preference(q.caller().value().toString()) // same shard copy for every page (F2)
                    .size(q.limit() + 1)
                    .trackTotalHits(t -> t.enabled(false))
                    .source(src -> src.filter(f -> f.includes(MESSAGE_FIELDS))) // never the body
                    .query(query -> query.bool(b -> b.filter(messageFilters(q)).must(text(q))))
                    .sort(messageSort(q.sort()))
                    .highlight(h -> h.preTags("\u2060" + START)
                            .postTags(END + "\u2060")
                            .fields("body", f -> f.fragmentSize(120)
                                    .numberOfFragments(1)
                                    .noMatchSize(120))
                            .fields("body.en", f -> f.fragmentSize(120).numberOfFragments(1)));
            if (q.after() != null) s.searchAfter(values(q.after()));
            return s;
        });
    }

    /** TRD 8.9 step 5 and ADR-020: both filters on every message query. Clients cannot remove them. */
    static List<Query> messageFilters(MessageQuery q) {
        var filters = new ArrayList<Query>();
        filters.add(term("workspace_id", q.workspace().value().toString()));
        filters.add(Query.of(f -> f.terms(t -> t.field("conversation_id")
                .terms(v -> v.value(q.conversations().stream()
                        .map(id -> FieldValue.of(id.value().toString()))
                        .toList())))));
        if (q.sender() != null) filters.add(term("sender_id", q.sender().value().toString()));
        if (q.notBefore() != null || q.before() != null)
            filters.add(Query.of(f -> f.range(r -> {
                r.field("created_at");
                if (q.notBefore() != null) r.gte(JsonData.of(q.notBefore().toString()));
                if (q.before() != null) r.lt(JsonData.of(q.before().toString()));
                return r;
            })));
        return filters;
    }

    /** TRD 11.3 and Q6: user text goes only into simple_query_string, which never fails on syntax (F1). */
    static Query text(MessageQuery q) {
        if (q.text() == null) return Query.of(m -> m.matchAll(a -> a));
        return Query.of(m -> m.simpleQueryString(s -> s.query(q.text())
                .fields("body^2", "body.en")
                .defaultOperator(Operator.And)
                .flags(f -> f.multiple("AND|OR|NOT|PHRASE|PRECEDENCE|WHITESPACE|ESCAPE"))));
    }

    /** Q7: relevance = _score, created_at desc, conversation_id, seq desc. date = the same without _score. */
    static List<SortOptions> messageSort(MessageSort sort) {
        var fields = new ArrayList<SortOptions>();
        if (sort == MessageSort.RELEVANCE) fields.add(order("_score", SortOrder.Desc));
        fields.add(order("created_at", SortOrder.Desc));
        fields.add(order("conversation_id", SortOrder.Asc));
        fields.add(order("seq", SortOrder.Desc));
        return fields;
    }

    private static SortOptions order(String name, SortOrder order) {
        return SortOptions.of(s -> s.field(f -> f.field(name).order(order)));
    }

    private static List<FieldValue> values(MessageSortKey k) {
        var values = new ArrayList<FieldValue>();
        if (k.score() != null) values.add(FieldValue.of(k.score().doubleValue()));
        values.add(FieldValue.of(k.createdAt()));
        values.add(FieldValue.of(k.conversationId().toString()));
        values.add(FieldValue.of(k.seq()));
        return values;
    }

    private static MessageSortKey key(List<FieldValue> values) {
        int i = values.size() - 3;
        return new MessageSortKey(
                i == 0 ? null : score(values),
                values.get(i).longValue(),
                UUID.fromString(values.get(i + 1).stringValue()),
                values.getLast().longValue());
    }

    private static double score(List<FieldValue> values) {
        var v = values.getFirst();
        return v.isLong() ? v.longValue() : v.doubleValue();
    }

    private static Query term(String field, String value) {
        return term(field, value, 1f);
    }

    private static Query term(String field, String value, float boost) {
        return Query.of(
                q -> q.term(t -> t.field(field).value(FieldValue.of(value)).boost(boost)));
    }

    private static Query match(String field, String value, float boost) {
        return Query.of(q -> q.match(t -> t.field(field)
                .query(FieldValue.of(value))
                .operator(Operator.And)
                .boost(boost)));
    }

    private record MessageSource(
            UUID conversation_id,
            UUID sender_id,
            long seq,
            Instant created_at,
            @Nullable Instant edited_at) {}

    private record MemberSource(
            UUID user_id,
            String username,
            @Nullable String nickname,
            @Nullable String email) {
        @Override
        public String toString() {
            return "MemberSource[redacted]";
        }
    }

    /** Prefer a fragment with a match: body (exact forms), then body.en (stemmed, F3), then body's no-match start. */
    private static MessageHit messageHit(Hit<MessageSource> hit) {
        var snippet = Highlights.parts(Highlights.best(hit.highlight(), "body", "body.en"));
        var m = Objects.requireNonNull(hit.source());
        return new MessageHit(
                UUID.fromString(hit.id()),
                new ConversationId(m.conversation_id()),
                new UserId(m.sender_id()),
                m.seq(),
                m.created_at(),
                m.edited_at(),
                snippet,
                key(hit.sort()));
    }

    @Override
    public HitPage<MemberHit> members(MemberQuery q) {
        var hits = search(memberRequest(q), MemberSource.class);
        return new HitPage<>(
                hits.stream()
                        .limit(q.limit())
                        .map(hit -> memberHit(hit, q.withEmail()))
                        .toList(),
                hits.size() > q.limit());
    }

    private static MemberHit memberHit(Hit<MemberSource> hit, boolean email) {
        var m = Objects.requireNonNull(hit.source());
        var parts = new java.util.EnumMap<MemberField, List<TextPart>>(MemberField.class);
        parts.put(
                MemberField.USERNAME,
                Highlights.parts(Highlights.best(hit.highlight(), "username.prefix", "username.part", "username")));
        parts.put(
                MemberField.NICKNAME,
                Highlights.parts(Highlights.best(hit.highlight(), "nickname.prefix", "nickname")));
        if (email) parts.put(MemberField.EMAIL, Highlights.parts(Highlights.best(hit.highlight(), "email.prefix")));
        return new MemberHit(
                new UserId(m.user_id()),
                m.username(),
                m.nickname(),
                email ? m.email() : null,
                Map.copyOf(parts),
                new MemberSortKey(score(hit.sort()), m.user_id()));
    }

    static SearchRequest memberRequest(MemberQuery q) {
        var text = q.text();
        var should = new ArrayList<>(List.of(
                term("username", text.toLowerCase(Locale.ROOT), 8f), // exact username first
                match("username.prefix", text, 4f), // "mar" finds maria.k (SRC-01)
                match("nickname.prefix", text, 3f), // "Mar" finds Maria; all words must match
                match("username.part", text, 2f), // "k" finds maria.k
                Query.of(x -> x.match(m -> m.field("nickname")
                        .query(FieldValue.of(text))
                        .fuzziness("AUTO")
                        .prefixLength(1)
                        .maxExpansions(50) // SRC-08, F5
                        .operator(Operator.And))),
                match("email.prefix", text, 1f))); // SRC-01: every member may match email
        var fields = new ArrayList<>(List.of("user_id", "username", "nickname"));
        if (q.withEmail()) fields.add("email"); // TRD 11.3: Members never get email
        String workspace = q.workspace().value().toString();
        return SearchRequest.of(s -> {
            s.index(IndexKind.MEMBERS.alias())
                    .routing(workspace)
                    .preference(q.caller().value().toString())
                    .size(q.limit() + 1)
                    .trackTotalHits(t -> t.enabled(false))
                    .source(src -> src.filter(f -> f.includes(fields)))
                    .query(query -> query.bool(b -> b.filter(term("workspace_id", workspace))
                            .should(should)
                            .minimumShouldMatch("1")))
                    .sort(order("_score", SortOrder.Desc), order("user_id", SortOrder.Asc))
                    .highlight(h -> {
                        h.preTags("\u2060" + START).postTags(END + "\u2060");
                        for (String field :
                                List.of("username", "username.prefix", "username.part", "nickname.prefix", "nickname"))
                            h.fields(field, f -> f.numberOfFragments(0));
                        if (q.withEmail()) h.fields("email.prefix", f -> f.numberOfFragments(0));
                        return h;
                    });
            if (q.after() != null)
                s.searchAfter(
                        FieldValue.of(q.after().score()),
                        FieldValue.of(q.after().userId().toString()));
            return s;
        });
    }

    @Override
    public Optional<UserId> memberByUsername(WorkspaceId workspace, String username) {
        String id = workspace.value().toString();
        var request = SearchRequest.of(s -> s.index(IndexKind.MEMBERS.alias())
                .routing(id)
                .size(1)
                .trackTotalHits(t -> t.enabled(false))
                .source(src -> src.filter(f -> f.includes("user_id")))
                .query(query -> query.bool(
                        b -> b.filter(term("workspace_id", id), term("username", username.toLowerCase(Locale.ROOT))))));
        return search(request, MemberSource.class).stream()
                .findFirst()
                .map(hit -> new UserId(hit.source().user_id()));
    }
}
