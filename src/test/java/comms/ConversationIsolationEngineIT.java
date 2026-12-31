package comms;

import static fixture.isolation.conversation.ConversationCase.*;
import static org.assertj.core.api.Assertions.*;

import fixture.isolation.*;
import fixture.isolation.conversation.*;
import fixture.web.*;
import java.util.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.test.annotation.DirtiesContext;

@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
            "springdoc.api-docs.enabled=true",
            "springdoc.packages-to-scan=comms,fixture.web,fixture.isolation.conversation",
            "comms.api.problem-type-base=https://docs.app.example/errors/",
            "comms.events.resubmission.cron=-"
        })
@Import({
    IsolatedPostgresTestConfiguration.class,
    IsolatedValkeyTestConfiguration.class,
    ProbeConfiguration.class,
    LeakyConversationController.class
})
@DirtiesContext
@Tag("isolation")
@DisplayName("NFR-10 conversation isolation")
class ConversationIsolationEngineIT {
    static final String BASE = "GET /v1/probe/workspaces/{workspaceId}/conversations",
            LEAK = BASE.replace("/probe/", "/probe/leaky/");
    static final ById secure = new ById(BASE + "/{id}", EnumSet.allOf(Kind.class), null),
            broken = new ById(LEAK + "/{id}", Set.of(Kind.GROUP), null);
    static final Listing list = new Listing(BASE, "/id"),
            leak = new Listing(LEAK, "/id"),
            messages = new Listing(BASE.replace("/probe/", "/probe/messages/"), "/id");
    ApiDocument doc;
    ProbeConversationWorld world;
    ConversationIsolationEngine engine;

    @BeforeEach
    void init(@LocalServerPort int port, @Autowired ProbeGroups groups) {
        var http = new IsolationClient(
                port,
                a -> "test-"
                        + switch (a) {
                            case OLIVIA -> "x";
                            case INES -> "y";
                            case MEHMET -> "left-group";
                            case SARA -> "removed-group";
                            default -> "user";
                        });
        world = new ProbeConversationWorld(http, groups);
        doc = ApiDocument.parse(http.get(null, "/v3/api-docs").toString());
        engine = new ConversationIsolationEngine(world, doc);
    }

    @Test
    void missing() {
        var cases = new ArrayList<ConversationCase>(List.of(
                secure, list, leak, messages, new ById("GET /v1/probe/conversations/{id}", Set.of(Kind.DIRECT), null)));
        cases.addAll(ConversationIsolationCatalog.CASES);
        assertThat(findings(doc, cases)).containsExactly("No conversation case for " + broken.key());
        cases.add(broken);
        assertThat(findings(doc, cases)).isEmpty();
    }

    @Test
    void outsidersAndClosed() {
        engine.unchanged(() -> assertThat(engine.byId(secure)).isEmpty());
        assertThat(engine.byId(broken)).hasSize(3).allMatch(f -> f.contains("N1 HTTP 200"));
    }

    @Test
    void pages() {
        engine.unchanged(() -> engine.listing(list));
        assertThat(world.http()
                        .get(Actor.OLIVIA, "/v1/probe/workspaces/" + world.org() + "/conversations")
                        .at("/items/0/id")
                        .asString())
                .isEqualTo(world.conversation(Kind.DIRECT).toString());
        assertThatThrownBy(() -> engine.listing(leak))
                .isInstanceOf(AssertionError.class)
                .hasMessageContaining("conversation ID");
        assertThatThrownBy(() -> engine.listing(messages))
                .isInstanceOf(AssertionError.class)
                .hasMessageContaining("N5 message");
    }

    @Test
    void writes() {
        assertThatThrownBy(() -> engine.unchanged(() -> world.scenario(true)))
                .isInstanceOf(AssertionError.class)
                .hasMessageContaining("C4");
    }

    @Test
    void replay() {
        world.replayScenarios().forEach(engine::replay);
        assertThatThrownBy(() -> engine.replay(world.scenario(false)))
                .isInstanceOf(AssertionError.class)
                .hasMessageContaining("N1 HTTP 200");
    }
}
