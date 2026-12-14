package com.lalo;

import static org.assertj.core.api.Assertions.assertThat;

import fixture.isolation.ApiDocument;
import org.junit.jupiter.api.*;

@Tag("isolation")
class TenantIsolationCatalogTests {
    @Test
    @DisplayName("NFR-10: every operation in api/openapi.json has an isolation case")
    void complete() throws Exception {
        assertThat(fixture.isolation.conversation.ConversationCase.findings(
                        ApiDocument.contract(), ConversationIsolationCatalog.CASES))
                .isEmpty();
        assertThat(TenantIsolationCatalog.CASES.findings(ApiDocument.contract()))
                .isEmpty();
    }
}
