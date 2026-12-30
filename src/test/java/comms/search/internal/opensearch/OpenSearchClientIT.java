package comms.search.internal.opensearch;

import static org.assertj.core.api.Assertions.assertThat;

import fixture.search.SearchEngine;
import fixture.search.SearchIndexTest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.opensearch.client.opensearch.OpenSearchClient;
import org.springframework.beans.factory.annotation.Autowired;

@SearchIndexTest
class OpenSearchClientIT {
    @Test
    @DisplayName("TRD 5, 11.5: the client reaches OpenSearch 3.6 with analysis-icu")
    void connects(@Autowired OpenSearchClient searchWrites, @Autowired SearchEngine engine) throws Exception {
        assertThat(searchWrites.info().version().number()).startsWith("3.6.");
        assertThat(engine.call("GET", "/_cat/plugins?format=json", null).toString())
                .contains("analysis-icu");
    }

    @Test
    @DisplayName("TRD 11.5: a write never creates an index of ours by itself")
    void noAutomaticIndexes(@Autowired SearchEngine engine) {
        engine.call("PUT", "/comms-surprise/_doc/1", "{}", 404);
        assertThat(engine.call("GET", "/comms-surprise", null, 404)
                        .get("status")
                        .asInt())
                .isEqualTo(404);
    }
}
