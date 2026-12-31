package comms.chat;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import comms.PostgresTestConfiguration;
import fixture.db.OwnerJdbc;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestInstance;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.testcontainers.postgresql.PostgreSQLContainer;

@SpringBootTest
@Import(PostgresTestConfiguration.class)
@TestInstance(TestInstance.Lifecycle.PER_CLASS)
class ChatRowLevelSecurityIT {
    private static final List<String> TABLES = List.of("chat.message", "chat.conversation_member", "chat.conversation");
    private final UUID a = UUID.randomUUID();
    private final UUID b = UUID.randomUUID();

    @MockitoBean
    JwtDecoder jwtDecoder;

    @Autowired
    PostgreSQLContainer db;

    @BeforeAll
    void seed() {
        var jdbc = new OwnerJdbc(db).client();
        for (var org : List.of(a, b)) {
            UUID conversation = UUID.randomUUID();
            jdbc.sql("""
                insert into chat.conversation(id,workspace_id,kind,name,created_by,member_count)
                values (?,?,'GROUP','Test',uuidv7(),1)
                """).params(conversation, org).update();
            jdbc.sql("""
                insert into chat.conversation_member(conversation_id,workspace_id,user_id)
                select id,workspace_id,created_by from chat.conversation where id=?
                """).param(conversation).update();
            jdbc.sql("""
                insert into chat.message(conversation_id,workspace_id,id,seq,kind,system_event)
                values (?,?,uuidv7(),1,'SYSTEM','{}')
                """).params(conversation, org).update();
        }
    }

    @AfterAll
    void cleanup() {
        var jdbc = new OwnerJdbc(db).client();
        for (String table : TABLES) {
            jdbc.sql("delete from " + table + " where workspace_id in (?,?)")
                    .params(a, b)
                    .update();
        }
    }

    private Connection app() throws SQLException {
        return DriverManager.getConnection(db.getJdbcUrl(), "comms_app", "local-app");
    }

    private static void scope(Statement s, UUID org) throws SQLException {
        s.execute("select set_config('comms.workspace_id','" + org + "',true)");
    }

    private static void visible(Statement s, UUID... expected) throws SQLException {
        for (String table : TABLES) {
            try (var rows = s.executeQuery("select workspace_id from " + table)) {
                for (UUID org : expected) {
                    assertThat(rows.next()).as(table).isTrue();
                    assertThat(rows.getObject(1, UUID.class)).isEqualTo(org);
                }
                assertThat(rows.next()).as(table).isFalse();
            }
        }
    }

    private static void denied(Statement s, String sql) {
        assertThatThrownBy(() -> s.execute(sql))
                .isInstanceOfSatisfying(
                        SQLException.class, e -> assertThat(e.getSQLState()).isEqualTo("42501"));
    }

    private String insertA() {
        return """
            insert into chat.conversation(id,workspace_id,kind,name,created_by,member_count)
            values (uuidv7(),'%s','GROUP','Test',uuidv7(),1)
            """.formatted(a);
    }

    @Test
    void freshConnectionHasNoAccessAndAutocommitDoesNotKeepScope() throws SQLException {
        try (var c = app();
                var s = c.createStatement()) {
            visible(s);
            try (var page = s.executeQuery(
                    "select c.id from chat.conversation_member m join chat.conversation c on c.id=m.conversation_id and c.workspace_id=m.workspace_id where c.kind='GROUP' and c.status='ACTIVE' and m.status='ACTIVE' order by c.id limit 500")) {
                assertThat(page.next()).isFalse();
            }
            denied(s, insertA());
            scope(s, a);
            visible(s);
            denied(s, insertA());
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void transactionEndClearsScopeOnSameConnection(boolean commit) throws SQLException {
        try (var c = app();
                var s = c.createStatement()) {
            c.setAutoCommit(false);
            scope(s, a);
            visible(s, a);
            if (commit) c.commit();
            else c.rollback();
            visible(s);
            denied(s, insertA());
            c.rollback();
        }
    }

    @Test
    @DisplayName("NFR-10: another organization cannot read, lock or change rows")
    void foreignRowsCannotBeReadLockedChangedOrInserted() throws SQLException {
        try (var c = app();
                var s = c.createStatement()) {
            c.setAutoCommit(false);
            scope(s, b);
            visible(s, b);
            String filter = " where workspace_id='" + a + "'";
            for (String table : TABLES) {
                try (var rows = s.executeQuery("select * from " + table + filter + " for update")) {
                    assertThat(rows.next()).isFalse();
                }
                assertThat(s.executeUpdate("update " + table + " set workspace_id=workspace_id" + filter))
                        .isZero();
            }
            try (var rows = s.executeQuery(
                    "select m.id from chat.message m join chat.conversation c on c.id=m.conversation_id where c.workspace_id='"
                            + a + "'")) {
                assertThat(rows.next()).isFalse();
            }
            denied(s, insertA());
            c.rollback();
            scope(s, b);
            denied(s, "update chat.conversation set workspace_id='" + a + "'");
            c.rollback();
        }
    }

    @Test
    void invalidScopeFailsAndPartitionsDenyDirectAccess() throws SQLException {
        try (var c = app();
                var s = c.createStatement()) {
            c.setAutoCommit(false);
            scope(s, a);
            denied(s, "select * from chat.message_p00");
            c.rollback();
            s.execute("select set_config('comms.workspace_id','malformed',true)");
            assertThatThrownBy(() -> s.executeQuery("select * from chat.message"))
                    .isInstanceOfSatisfying(
                            SQLException.class, e -> assertThat(e.getSQLState()).isEqualTo("22P02"));
            c.rollback();
        }
    }

    @Test
    void scopedDirectPairConflictReturnsNoSecondRow() throws SQLException {
        try (var c = app();
                var s = c.createStatement()) {
            c.setAutoCommit(false);
            scope(s, a);
            String open = """
                insert into chat.conversation(id,workspace_id,kind,created_by,member_count,user_low,user_high)
                select uuidv7(),workspace_id,'DIRECT',created_by,2,least(created_by,id),greatest(created_by,id)
                from chat.conversation where kind='GROUP'
                on conflict (workspace_id,user_low,user_high) where kind='DIRECT' do nothing returning id
                """;
            try (var first = s.executeQuery(open)) {
                assertThat(first.next()).isTrue();
            }
            try (var retry = s.executeQuery(open)) {
                assertThat(retry.next()).isFalse();
            }
            c.rollback();
        }
    }
}
