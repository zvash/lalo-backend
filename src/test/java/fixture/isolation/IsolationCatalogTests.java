package fixture.isolation;

import static fixture.isolation.IsolationCase.*;
import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.*;
import java.util.*;
import org.junit.jupiter.api.*;

@Tag("isolation")
class IsolationCatalogTests {
    static final String POST = "POST /v1/x/{orgId}/{id}",
            DELETE = "DELETE /v1/x/{orgId}/{id}",
            GET = "GET /v1/me",
            PREVIEW = "GET /v1/invitations/{token}";
    static final Tenant create =
            tenant(POST).resource("id", Resource.A_INVITATION).body(Map.of("name", "Test"));
    static final Tenant delete = tenant(DELETE).resource("id", Resource.A_INVITATION);
    static final OwnData profile = ownData(GET, "profile", Check.PROFILE);
    static final Token preview = token(PREVIEW, "capability", Check.PREVIEW);
    static final IsolationCatalog full = IsolationCatalog.of(create, delete, profile, preview);
    String source;
    ApiDocument doc;

    @BeforeEach
    void load() throws Exception {
        source = Files.readString(Path.of("src/test/resources/isolation/routes.json"));
        doc = ApiDocument.parse(source);
    }

    @Test
    void requiresQuerySample() throws Exception {
        String key = "GET /v1/workspaces/{workspaceId}/search/members";
        var contract = ApiDocument.contract();
        var issue = key + ": missing query sample for q";
        assertThat(IsolationCatalog.of(tenant(key)).findings(contract)).contains(issue);
        assertThat(IsolationCatalog.of(tenant(key).query(Map.of("q", "a"))).findings(contract))
                .doesNotContain(issue);
    }

    @Test
    void requiresMappedBodyUuid() throws Exception {
        var contract = ApiDocument.contract();
        var key = "POST /v1/workspaces/{workspaceId}/conversations/direct";
        var sample = tenant(key).body(Map.of("userId", UUID.randomUUID().toString()));
        assertThat(IsolationCatalog.of(sample).findings(contract)).contains(key + ": choose a Resource for /userId.");
        assertThat(IsolationCatalog.of(sample.bodyResource("/unknown", Resource.A_USER))
                        .findings(contract))
                .contains(key + ": remove unused resources.");
        assertThat(IsolationCatalog.of(
                                sample.bodyResource("/userId", Resource.A_USER).body(Map.of("userId", "bad")))
                        .findings(contract))
                .contains(key + ": invalid body resource or schema.");
    }

    @Test
    void readsReferencesAndEffectiveSecurity() {
        assertThat(doc.keys()).containsExactly(PREVIEW, GET, DELETE, POST);
        assertThat(doc.get(POST).tenant()).isTrue();
        assertThat(doc.get(PREVIEW).anonymous()).isTrue();
        assertThat(full.findings(doc)).isEmpty();
    }

    @Test
    void reportsCoverage() {
        assertThat(IsolationCatalog.of(profile, profile, tenant("GET /v1/old")).findings(doc))
                .contains(
                        GET + ": duplicate isolation case.",
                        "The isolation case for GET /v1/old matches no operation. Remove it.",
                        "No isolation case for " + DELETE + ". Add tenant(\"" + DELETE
                                + "\") to TenantIsolationCatalog (TRD 12.4).");
    }

    @Test
    void checksKindsAndReasons() {
        assertThat(IsolationCatalog.of(ownData(DELETE, "", null), tenant(GET), ownData(PREVIEW, "wrong", Check.PREVIEW))
                        .findings(doc))
                .contains(
                        DELETE + " has a tenant ID and needs a tenant case.",
                        GET + " has no tenant ID.",
                        DELETE + ": supply a reason and a check.",
                        PREVIEW + " is public and needs a token case with a reason.",
                        PREVIEW + ": add a resource kind or a token case.");
    }

    @Test
    void requiresValidSamplesAndExactResources() {
        assertThat(IsolationCatalog.of(tenant(POST).body(Map.of()), delete.resource("other", Resource.A_MEMBER))
                        .findings(doc))
                .contains(
                        POST + ": choose a Resource for id.",
                        POST + ": the sample body does not match Input.",
                        DELETE + ": remove unused resources.");
        assertThat(full.findings(ApiDocument.parse(source.replace("schemas/Input", "schemas/Unknown"))))
                .isNotEmpty();
    }

    @Test
    void rejectsUnsupportedInputs() {
        for (String changed : List.of(
                source.replace("\"delete\"", "\"head\""),
                source.replace("\"path\"", "\"query\""),
                source.replace("parameters/org", "parameters/missing"),
                source.replace(
                        "\"get\":{}",
                        "\"get\":{\"parameters\":[{\"in\":\"header\",\"name\":\"required\",\"required\":true}]}")))
            assertThat(full.findings(ApiDocument.parse(changed))).isNotEmpty();
    }
}
