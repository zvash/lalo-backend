package comms.search.internal.opensearch;

import comms.search.internal.index.DayTotal;
import comms.search.internal.index.IndexKind;
import comms.search.internal.index.IndexWrite;
import comms.search.internal.index.IndexWriteException;
import comms.search.internal.index.MissingIndexException;
import comms.search.internal.index.SearchIndex;
import comms.search.internal.index.SearchUnavailableException;
import comms.shared.UserId;
import comms.shared.WorkspaceId;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.opensearch.client.json.JsonData;
import org.opensearch.client.opensearch.OpenSearchClient;
import org.opensearch.client.opensearch._types.Conflicts;
import org.opensearch.client.opensearch._types.FieldValue;
import org.opensearch.client.opensearch._types.Refresh;
import org.opensearch.client.opensearch._types.SortOrder;
import org.opensearch.client.opensearch._types.VersionType;
import org.opensearch.client.opensearch._types.aggregations.CalendarInterval;
import org.opensearch.client.opensearch._types.query_dsl.Query;
import org.opensearch.client.opensearch.core.BulkRequest;
import org.opensearch.client.opensearch.core.bulk.BulkOperation;
import org.opensearch.client.opensearch.core.bulk.BulkResponseItem;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;

@Component
class OpenSearchIndex implements SearchIndex {
    private static final int ID_PAGE = 1_000;

    private final EngineGate gate;
    private final OpenSearchClient writes;
    private final OpenSearchClient administration;

    OpenSearchIndex(
            EngineGate gate,
            @Qualifier("searchWrites") OpenSearchClient writes,
            @Qualifier("searchAdministration") OpenSearchClient administration) {
        this.gate = gate;
        this.writes = writes;
        this.administration = administration;
    }

    @Override
    public void write(IndexKind kind, Collection<Integer> versions, List<IndexWrite> changes) {
        if (changes.isEmpty()) return;
        var bulk = new BulkRequest.Builder();
        for (int version : versions) for (var change : changes) bulk.operations(operation(kind.index(version), change));
        // A listener writes one document and must fail fast. A batch of long messages may take longer.
        var client = changes.size() == 1 ? writes : administration;
        var response = gate.call(() -> client.bulk(bulk.build()));
        if (response.errors()) response.items().forEach(OpenSearchIndex::check);
    }

    private static BulkOperation operation(String index, IndexWrite change) {
        var routing = change.workspaceId().value().toString();
        if (change.document() == null)
            return BulkOperation.of(op -> op.delete(delete -> delete.index(index)
                    .id(change.id())
                    .routing(routing)
                    .version(change.version())
                    .versionType(VersionType.External)));
        return BulkOperation.of(op -> op.index(put -> put.index(index)
                .id(change.id())
                .routing(routing)
                .version(change.version())
                .versionType(VersionType.External)
                .document(change.document())));
    }

    /** 409 means that the index already has this version or a newer one, so there is nothing left to do. */
    private static void check(BulkResponseItem item) {
        if (item.error() == null || item.status() == 409) return;
        var type = String.valueOf(item.error().type());
        if (type.equals("index_not_found_exception")) throw new MissingIndexException();
        if (item.status() == 429 || item.status() >= 500)
            throw new SearchUnavailableException("The search engine refused a write: " + type);
        throw new IndexWriteException(type);
    }

    @Override
    public void purge(IndexKind kind, Collection<Integer> versions, WorkspaceId workspace) {
        for (int version : versions) {
            var name = kind.index(version);
            // Delete by query uses a search snapshot. Include writes awaiting the next refresh.
            refresh(name);
            var response = gate.call(() -> administration.deleteByQuery(request -> request.index(kind.index(version))
                    .routing(workspace.value().toString())
                    .conflicts(Conflicts.Proceed)
                    .refresh(Refresh.True)
                    .query(workspace(workspace))));
            if (Boolean.TRUE.equals(response.timedOut()) || !response.failures().isEmpty())
                throw new SearchUnavailableException("The purge did not finish");
            if (response.versionConflicts() != null && response.versionConflicts() > 0) {
                // A concurrent delivery may have deleted the same documents.
                refresh(name);
                var remaining = gate.call(() -> administration.count(request -> request.index(name)
                        .routing(workspace.value().toString())
                        .query(workspace(workspace))));
                if (remaining.shards().failed() != 0 || remaining.count() != 0)
                    throw new SearchUnavailableException("Some documents changed during the purge");
            }
        }
    }

    private void refresh(String name) {
        var result = gate.call(() -> administration.indices().refresh(request -> request.index(name)));
        if (result.shards().failed() != 0) throw new SearchUnavailableException("The purge refresh did not finish");
    }

    @Override
    public Map<LocalDate, DayTotal> messagesByDay(int version, WorkspaceId workspace, Instant from, Instant to) {
        var days = new HashMap<LocalDate, DayTotal>();
        var response = gate.call(() -> administration.search(
                search -> search.index(IndexKind.MESSAGES.index(version))
                        .routing(workspace.value().toString())
                        .size(0)
                        .query(query -> query.bool(bool -> bool.filter(workspace(workspace))
                                .filter(filter -> filter.range(range -> range.field("created_at")
                                        .gte(JsonData.of(from.toString()))
                                        .lt(JsonData.of(to.toString()))))))
                        .aggregations("days", days1 -> days1.dateHistogram(histogram -> histogram
                                        .field("created_at")
                                        .calendarInterval(CalendarInterval.Day)
                                        .minDocCount(1))
                                .aggregations("versions", sum -> sum.sum(value -> value.field("version")))),
                Void.class));
        for (var bucket :
                response.aggregations().get("days").dateHistogram().buckets().array())
            days.put(
                    LocalDate.parse(bucket.keyAsString().substring(0, 10)),
                    new DayTotal(
                            bucket.docCount(),
                            Math.round(
                                    bucket.aggregations().get("versions").sum().value())));
        return days;
    }

    @Override
    public Set<UserId> memberIds(int version, WorkspaceId workspace) {
        var ids = new HashSet<UserId>();
        String after = null;
        while (true) {
            var last = after;
            var hits = gate.call(() -> administration.search(
                            search -> {
                                search.index(IndexKind.MEMBERS.index(version))
                                        .routing(workspace.value().toString())
                                        .size(ID_PAGE)
                                        .source(source -> source.fetch(false))
                                        .query(workspace(workspace))
                                        .sort(sort -> sort.field(
                                                field -> field.field("user_id").order(SortOrder.Asc)));
                                return last == null ? search : search.searchAfter(FieldValue.of(last));
                            },
                            Void.class))
                    .hits()
                    .hits();
            for (var hit : hits) {
                after = hit.id().substring(hit.id().indexOf(':') + 1);
                ids.add(new UserId(UUID.fromString(after)));
            }
            if (hits.size() < ID_PAGE) return ids;
        }
    }

    private static Query workspace(WorkspaceId workspace) {
        return Query.of(query -> query.term(term ->
                term.field("workspace_id").value(FieldValue.of(workspace.value().toString()))));
    }
}
