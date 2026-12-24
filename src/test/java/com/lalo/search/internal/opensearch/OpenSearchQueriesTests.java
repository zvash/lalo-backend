package com.lalo.search.internal.opensearch;

import static org.assertj.core.api.Assertions.*;

import com.lalo.search.internal.query.MemberQuery;
import com.lalo.search.internal.query.MessageQuery;
import com.lalo.search.internal.query.MessageSort;
import com.lalo.search.internal.query.MessageSortKey;
import com.lalo.shared.ConversationId;
import com.lalo.shared.OrgId;
import com.lalo.shared.UserId;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.opensearch.client.opensearch.core.SearchRequest;

class OpenSearchQueriesTests {
    final OrgId org = new OrgId(UUID.randomUUID());
    final ConversationId id = new ConversationId(UUID.randomUUID());
    final UserId user = new UserId(UUID.randomUUID());

    private tools.jackson.databind.JsonNode json(SearchRequest request) {
        var mapper = new org.opensearch.client.json.jackson3.JacksonJsonpMapper();
        var out = new java.io.StringWriter();
        try (var generator = mapper.jsonProvider().createGenerator(out)) {
            request.serialize(generator, mapper);
        }
        return new tools.jackson.databind.ObjectMapper().readTree(out.toString());
    }

    @Test
    @DisplayName("SRC-07 Every message request restricts organization and conversations")
    void everyMessageQueryHasBothFilters() {
        for (var sort : MessageSort.values())
            for (int bits = 0; bits < 32; bits++) {
                var key = new MessageSortKey(sort == MessageSort.DATE ? null : 1d, 1, id.value(), 1);
                var query = new MessageQuery(
                        org,
                        List.of(id),
                        (bits & 1) == 0 ? null : "probe",
                        (bits & 2) == 0 ? null : user,
                        (bits & 4) == 0 ? null : Instant.EPOCH,
                        (bits & 8) == 0 ? null : Instant.now(),
                        sort,
                        (bits & 16) == 0 ? null : key,
                        5,
                        user);
                var request = OpenSearchQueries.messageRequest(query);
                assertThat(request.routing()).isEqualTo(org.value().toString());
                assertThat(request.preference()).isEqualTo(user.value().toString());
                var body = json(request);
                var filters = body.at("/query/bool/filter");
                assertThat(filters.size()).isEqualTo(2 + ((bits & 2) == 0 ? 0 : 1) + ((bits & 12) == 0 ? 0 : 1));
                assertThat(filters.at("/0/term/org_id/value").asString())
                        .isEqualTo(org.value().toString());
                assertThat(filters.at("/1/terms/conversation_id/0").asString())
                        .isEqualTo(id.value().toString());
                assertThat(body.has("search_after")).isEqualTo((bits & 16) != 0);
                if (query.text() != null) {
                    assertThat(body.at("/query/bool/must/0/simple_query_string/query")
                                    .asString())
                            .isEqualTo(query.text());
                    assertThat(body.toString()).containsOnlyOnce(query.text());
                }
            }
    }

    @Test
    void email() {
        for (boolean show : List.of(true, false)) {
            var body = json(OpenSearchQueries.memberRequest(new MemberQuery(org, "abc", show, null, 1, user)));
            assertThat(body.at("/_source/includes").toString().contains("email"))
                    .isEqualTo(show);
            assertThat(body.at("/highlight/fields").has("email.prefix")).isEqualTo(show);
        }
    }
}
