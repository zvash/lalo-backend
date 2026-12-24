package com.lalo;

import static com.lalo.TenantIsolationCatalog.CASES;
import static fixture.isolation.IsolationCase.tenant;
import static org.assertj.core.api.Assertions.assertThat;

import fixture.isolation.*;
import fixture.isolation.leaky.LeakyIsolationConfiguration;
import fixture.mail.*;
import java.util.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.web.context.WebApplicationContext;
import org.testcontainers.postgresql.PostgreSQLContainer;

@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
            // Keep Tomcat's 100th request from adding Connection: close to just one reply in a pair.
            "server.tomcat.max-keep-alive-requests=-1",
            "springdoc.api-docs.enabled=true",
            "lalo.search.indexing.enabled=true",
            "springdoc.packages-to-scan=com.lalo,fixture.isolation.leaky",
            "lalo.api.problem-type-base=https://docs.lalo.example/errors/",
            "lalo.events.resubmission.cron=-"
        })
@Import({
    OpenSearchTestConfiguration.class,
    IsolatedPostgresTestConfiguration.class,
    IsolatedValkeyTestConfiguration.class,
    MailTestConfiguration.class,
    LeakyIsolationConfiguration.class
})
@DirtiesContext
@Tag("isolation")
@DisplayName("NFR-10 tenant isolation failures")
class TenantIsolationNegativeIT {
    static final String BASE = "GET /v1/orgs/{orgId}/isolation-leak/",
            MEMBER = BASE + "members/{userId}",
            OUTSIDE = "GET /v1/isolation-leak/{orgId}",
            GUARD = BASE + "unguarded",
            UNLISTED = BASE + "unlisted";
    ApiDocument doc;
    IsolationClient http;

    @BeforeEach
    void init(@LocalServerPort int port) {
        http = new IsolationClient(port, TokenSource.probes());
        doc = ApiDocument.parse(http.get(null, "/v3/api-docs").toString());
    }

    @Test
    void missing() {
        assertThat(CASES.findings(doc))
                .containsExactlyInAnyOrderElementsOf(List.of(MEMBER, OUTSIDE, GUARD, UNLISTED).stream()
                        .map(k -> "No isolation case for " + k + ". Add tenant(\"" + k
                                + "\") to TenantIsolationCatalog (TRD 12.4).")
                        .toList());
    }

    private List<IsolationCase> complete() {
        var cases = new ArrayList<>(CASES.cases());
        cases.addAll(List.of(
                tenant(MEMBER).resource("userId", Resource.A_MEMBER),
                tenant(OUTSIDE),
                tenant(GUARD),
                tenant(UNLISTED)));
        return cases;
    }

    @Test
    void stale() {
        var cases = complete();
        cases.add(tenant("GET /v1/orgs/{orgId}/gone"));
        assertThat(new IsolationCatalog(cases).findings(doc))
                .containsExactly("The isolation case for GET /v1/orgs/{orgId}/gone matches no operation. Remove it.");
    }

    @Test
    void undocumented(@Autowired WebApplicationContext context) {
        assertThat(LiveRoutes.findings(context, doc, "fixture.isolation.leaky."))
                .contains(
                        "Undocumented GET /v1/hidden",
                        "Functional route functionalFixture",
                        "Undocumented non-REST route /v1/hidden-url");
    }

    @Test
    void broken(
            @Autowired PostgreSQLContainer db,
            @Autowired ControlledMailSender mail,
            @Autowired org.springframework.data.redis.core.StringRedisTemplate redis) {
        var world = new TenantWorld(http, new StateDigest(db, mail));
        world.awaitSearch();
        var engine = new TenantIsolationEngine(world, doc, redis);
        engine.profileEdit(CASES);
        var failures = new TreeMap<String, List<String>>();
        for (var probe : new TenantIsolationEngine(world, doc, redis).probes(new IsolationCatalog(complete()))) {
            var issues = probe.check().get();
            if (!issues.isEmpty())
                failures.put(
                        probe.label().split(" ")[1] + " "
                                + probe.label().substring(probe.label().indexOf("GET ")),
                        issues);
        }
        assertThat(failures).hasSize(9);
        for (String p : List.of("P4", "P5"))
            assertThat(failures.get(p + " " + MEMBER))
                    .contains("N1 HTTP 200", "N5 member email")
                    .noneMatch(s -> s.startsWith("reference"));
        for (String p : List.of("P1", "P2", "P3")) {
            assertThat(failures.get(p + " " + OUTSIDE))
                    .contains("N1 HTTP 200", "N5 organization name")
                    .noneMatch(s -> s.startsWith("reference"));
            assertThat(failures.get(p + " " + GUARD)).contains("N1 HTTP 500");
        }
        assertThat(failures.get("P1 " + GUARD)).contains("reference N1 HTTP 500");
        assertThat(failures.get("P6 " + GUARD)).contains("P6 HTTP 500");
    }
}
