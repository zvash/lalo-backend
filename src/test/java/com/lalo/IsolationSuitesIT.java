package com.lalo;

import static com.lalo.TenantIsolationCatalog.CASES;
import static fixture.isolation.NoData.*;

import fixture.isolation.*;
import fixture.isolation.conversation.*;
import fixture.keycloak.DevKeycloak;
import fixture.mail.*;
import java.util.stream.Stream;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.parallel.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.*;
import org.springframework.web.context.WebApplicationContext;
import org.testcontainers.postgresql.PostgreSQLContainer;

@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
            // Keep Tomcat's 100th request from adding Connection: close to just one reply in a pair.
            "server.tomcat.max-keep-alive-requests=-1",
            "springdoc.api-docs.enabled=true",
            "lalo.search.indexing.enabled=true",
            "lalo.api.problem-type-base=https://docs.lalo.example/errors/",
            "lalo.events.resubmission.cron=-"
        })
@Import({
    OpenSearchTestConfiguration.class,
    IsolatedPostgresTestConfiguration.class,
    IsolatedValkeyTestConfiguration.class,
    MailTestConfiguration.class,
    com.lalo.chat.ExitCleanupHold.class
})
@TestExecutionListeners(
        listeners = IsolationSuitesIT.CloseAfterBoth.class,
        mergeMode = TestExecutionListeners.MergeMode.MERGE_WITH_DEFAULTS)
@Tag("isolation")
@Execution(ExecutionMode.SAME_THREAD)
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
@TestClassOrder(ClassOrderer.OrderAnnotation.class)
@org.springframework.test.context.bean.override.mockito.MockitoSpyBean(
        types = com.lalo.chat.internal.group.OrganizationExits.class)
class IsolationSuitesIT {
    // Nested classes inherit @DirtiesContext and would close the shared database after the first suite.
    public static class CloseAfterBoth implements TestExecutionListener {
        @Override
        public void afterTestClass(TestContext test) {
            if (test.getTestClass() == IsolationSuitesIT.class)
                test.markApplicationContextDirty(DirtiesContext.HierarchyMode.CURRENT_LEVEL);
        }
    }

    @Nested
    @Order(2)
    @TestInstance(TestInstance.Lifecycle.PER_CLASS)
    @TestMethodOrder(MethodOrderer.OrderAnnotation.class)
    class ConversationIsolation {
        @Test
        @Order(1)
        void rejoinedOutsiders(@Autowired com.lalo.chat.ExitCleanupHold hold) {
            var engine = new ConversationIsolationEngine(chat, doc);
            for (var role : java.util.List.of(
                    ConversationCase.Outsider.LEFT_ORGANIZATION, ConversationCase.Outsider.REJOINED_BEFORE_CLEANUP)) {
                try {
                    if (role == ConversationCase.Outsider.REJOINED_BEFORE_CLEANUP) hold.fail();
                    engine.replay(chat.rejoin(role));
                    require(chat.outsiders(ConversationCase.Kind.GROUP).containsKey(role), "rejoined outsider");
                    engine.unchanged(() -> {
                        for (var entry : ConversationIsolationCatalog.CASES) {
                            if (entry instanceof ConversationCase.ById c
                                    && c.kinds().contains(ConversationCase.Kind.GROUP)) passed(engine.byId(c));
                            if (entry instanceof ConversationCase.Search c) engine.search(c);
                            if (entry instanceof ConversationCase.Listing c) engine.listing(c);
                        }
                    });
                } finally {
                    chat.finishRejoin();
                    hold.resume();
                }
            }
        }
        // The extra group participants join another organization after the own-data probes.
        @BeforeAll
        void setupChat() {
            chat = new ChatConversationWorld(world);
        }

        @TestFactory
        Stream<DynamicTest> replay() {
            var engine = new ConversationIsolationEngine(chat, doc);
            return chat.replayScenarios().stream().map(s -> DynamicTest.dynamicTest(s.name(), () -> engine.replay(s)));
        }

        @TestFactory
        Stream<DynamicTest> searches() {
            var engine = new ConversationIsolationEngine(chat, doc);
            return ConversationIsolationCatalog.CASES.stream()
                    .filter(ConversationCase.Search.class::isInstance)
                    .map(ConversationCase.Search.class::cast)
                    .map(c -> DynamicTest.dynamicTest(
                            "SRC-07 " + c.key(), () -> engine.unchanged(() -> engine.search(c))));
        }

        @TestFactory
        Stream<DynamicTest> listings() {
            var engine = new ConversationIsolationEngine(chat, doc);
            return ConversationIsolationCatalog.CASES.stream()
                    .filter(ConversationCase.Listing.class::isInstance)
                    .map(ConversationCase.Listing.class::cast)
                    .map(c ->
                            DynamicTest.dynamicTest("C3 " + c.key(), () -> engine.unchanged(() -> engine.listing(c))));
        }

        @TestFactory
        Stream<DynamicTest> byId() {
            var engine = new ConversationIsolationEngine(chat, doc);
            return ConversationIsolationCatalog.CASES.stream()
                    .filter(ConversationCase.ById.class::isInstance)
                    .map(ConversationCase.ById.class::cast)
                    .map(c -> DynamicTest.dynamicTest(
                            "C1 C4 " + c.key(), () -> engine.unchanged(() -> passed(engine.byId(c)))));
        }

        @Test
        @DisplayName("NFR-10 conversation coverage")
        void coverage(@Autowired WebApplicationContext shared) {
            require(shared == context, "shared context");
            passed(fixture.isolation.conversation.ConversationCase.findings(doc, ConversationIsolationCatalog.CASES));
        }
    }

    @DynamicPropertySource
    static void keycloak(DynamicPropertyRegistry registry) {
        DevKeycloak.CONTAINER.start();
        String issuer = DevKeycloak.baseUrl() + "/realms/lalo";
        registry.add("spring.security.oauth2.resourceserver.jwt.issuer-uri", () -> issuer);
        registry.add(
                "spring.security.oauth2.resourceserver.jwt.jwk-set-uri",
                () -> issuer + "/protocol/openid-connect/certs");
    }

    @Autowired
    WebApplicationContext context;

    @Autowired
    StringRedisTemplate redis;

    ApiDocument doc;
    TenantWorld world;
    ChatConversationWorld chat;

    @BeforeAll
    void setup(@LocalServerPort int port, @Autowired ControlledMailSender mail, @Autowired PostgreSQLContainer db) {
        var http = new IsolationClient(port, TokenSource.keycloak());
        doc = ApiDocument.parse(http.get(null, "/v3/api-docs").toString());
        world = new TenantWorld(http, new StateDigest(db, mail));
        world.awaitSearch();
    }

    @Nested
    @Order(1)
    class TenantIsolation {
        @Test
        @DisplayName("NFR-10 live public operations")
        void coverage() throws Exception {
            passed(CASES.findings(doc));
            require(doc.keys().equals(ApiDocument.contract().keys()), "contract drift");
            passed(LiveRoutes.findings(context, doc, "com.lalo."));
        }

        @TestFactory
        Stream<DynamicTest> isolation() {
            return new TenantIsolationEngine(world, doc, redis)
                    .probes(CASES).stream().map(p -> DynamicTest.dynamicTest(p.label(), p::run));
        }

        @Test
        void ownProfile() {
            new TenantIsolationEngine(world, doc, redis).profileEdit(CASES);
        }
    }
}
