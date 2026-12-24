package com.lalo.search.internal.opensearch;

import static org.assertj.core.api.Assertions.assertThat;

import fixture.search.SearchIndexTest;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.opensearch.client.opensearch.OpenSearchClient;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;

@SearchIndexTest
class SearchClientIsolationIT {
    @Test
    @DisplayName("SRC-02: slow searches cannot use the indexing connection pool")
    void separateTransport(
            @Autowired @Qualifier("searchQueries") OpenSearchClient queries,
            @Autowired @Qualifier("searchWrites") OpenSearchClient writes,
            @Autowired @Qualifier("searchAdministration") OpenSearchClient admin) {
        assertThat(queries._transport()).isNotSameAs(writes._transport()).isNotSameAs(admin._transport());
    }
}
