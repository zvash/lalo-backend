package comms.chat;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import comms.PostgresTestConfiguration;
import fixture.db.OwnerJdbc;
import java.util.List;
import java.util.UUID;
import java.util.stream.IntStream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.testcontainers.postgresql.PostgreSQLContainer;

@SpringBootTest
@Import(PostgresTestConfiguration.class)
class ChatSchemaIT {
    @MockitoBean
    JwtDecoder jwtDecoder;

    private final OwnerJdbc owner;

    @Autowired
    ChatSchemaIT(PostgreSQLContainer db) {
        owner = new OwnerJdbc(db);
    }

    private final UUID org = UUID.randomUUID();

    private JdbcClient.StatementSpec fixture(JdbcClient jdbc, String sql) {
        return jdbc.sql(sql).param("org", org);
    }

    private void seed(JdbcClient jdbc) {
        fixture(jdbc, """
                insert into chat.conversation(id,workspace_id,kind,created_by,member_count,user_low,user_high,name)
                select uuidv7(), :org, 'DIRECT', lo, 2, lo, hi, null::text
                from (select '10000000-0000-4000-8000-000000000001'::uuid lo, '80000000-0000-4000-8000-000000000002'::uuid hi) pair
                """).update();
        fixture(jdbc, """
                insert into chat.conversation(id,workspace_id,kind,created_by,member_count,name)
                select uuidv7(),workspace_id,'GROUP',created_by,1,repeat('😀',80)
                from chat.conversation
                where workspace_id=:org and kind='DIRECT'
                """).update();
        fixture(jdbc, """
                insert into chat.conversation_member(conversation_id,workspace_id,user_id,role)
                select id,workspace_id,created_by,'CREATOR' from chat.conversation where workspace_id=:org and kind='GROUP'
                """).update();
        fixture(jdbc, """
                insert into chat.message(conversation_id,workspace_id,seq,id,kind,sender_id,client_msg_id,body)
                select id,workspace_id,1,uuidv7(),'USER',user_low,uuidv7(),repeat('😀',10000)
                from chat.conversation where workspace_id=:org and kind='DIRECT'
                """).update();
        fixture(jdbc, """
                insert into chat.message(conversation_id,workspace_id,seq,id,kind,system_event)
                select id,workspace_id,n,uuidv7(),'SYSTEM','{}' from chat.conversation cross join generate_series(1,2) n
                where workspace_id=:org and kind='GROUP'
                """).update();
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', textBlock = """
        DIRECT | user_high=null | conversation_direct_check
        DIRECT | user_high=user_low | conversation_direct_check
        DIRECT | user_high=user_low,user_low=user_high | conversation_direct_check
        DIRECT | name='dm' | conversation_direct_check
        DIRECT | member_count=1 | conversation_direct_state_check
        DIRECT | status='CLOSED',closed_at=now(),member_count=0 | conversation_closed_check
        GROUP | kind='OTHER' | conversation_kind_check
        GROUP | status='OTHER' | conversation_closed_check
        GROUP | name='' | conversation_group_check
        GROUP | name=repeat('😀',81) | conversation_group_check
        GROUP | user_low=created_by | conversation_group_check
        GROUP | closed_at=now() | conversation_closed_check
        GROUP | status='CLOSED',closed_at=now() | conversation_closed_check
        GROUP | status='CLOSED',member_count=0 | conversation_closed_check
        GROUP | member_count=-1 | conversation_counts_check
        GROUP | last_seq=-1 | conversation_counts_check
        MEMBER | role='ADMIN' | conversation_member_role_check
        MEMBER | status='OTHER' | conversation_member_ended_check
        MEMBER | end_reason='LEFT_WORKSPACE' | conversation_member_ended_check
        MEMBER | status='ENDED',end_reason='LEFT_WORKSPACE' | conversation_member_ended_check
        MEMBER | status='ENDED',ended_at=now(),end_reason='OTHER' | conversation_member_end_reason_check
        MEMBER | status='ENDED',ended_at=now(),end_reason='LEFT' | conversation_member_actor_check
        MEMBER | status='ENDED',ended_at=now(),end_reason='LEFT',ended_by=uuidv7() | conversation_member_actor_check
        MEMBER | status='ENDED',ended_at=now(),end_reason='REMOVED_BY_CREATOR' | conversation_member_actor_check
        MEMBER | status='ENDED',ended_at=now(),end_reason='REMOVED_BY_CREATOR',ended_by=user_id | conversation_member_actor_check
        MEMBER | status='ENDED',ended_at=now(),end_reason='LEFT_WORKSPACE',ended_by=user_id | conversation_member_actor_check
        MEMBER | last_read_seq=-1 | conversation_member_seq_check
        MEMBER | joined_seq=-1 | conversation_member_seq_check
        USER | kind='OTHER' | message_kind_check
        USER | sender_id=null | message_user_check
        USER | client_msg_id=null | message_user_check
        USER | body=null | message_user_check
        USER | deleted_at=now() | message_user_check
        USER | system_event='{}' | message_user_check
        USER | seq=0 | message_numbers_check
        USER | version=0 | message_numbers_check
        USER | body=repeat('a',10001) | message_body_check
        SYSTEM | body='text' | message_system_check
        SYSTEM | edited_at=now() | message_system_check
        SYSTEM | deleted_at=now() | message_system_check
        SYSTEM | system_event=null | message_system_check
        SYSTEM | system_event='[]' | message_system_event_check
        """)
    void rejectsInvalidRows(String kind, String change, String constraint) {
        owner.rollback(jdbc -> {
            seed(jdbc);
            String table =
                    switch (kind) {
                        case "MEMBER" -> "conversation_member";
                        case "DIRECT", "GROUP" -> "conversation";
                        default -> "message";
                    };
            String filter = " where workspace_id=:org" + (kind.equals("MEMBER") ? "" : " and kind='" + kind + "'");
            rejects(jdbc, "update chat." + table + " set " + change + filter, constraint);
        });
    }

    private void rejects(JdbcClient jdbc, String sql, String constraint) {
        assertThatThrownBy(() -> fixture(jdbc, sql).update())
                .isInstanceOf(DataIntegrityViolationException.class)
                .rootCause()
                .hasMessageContaining(constraint);
    }

    @Test
    @DisplayName("CHT-01: one direct conversation per pair in each organization")
    void directPairIsUniqueOnlyInItsOrganization() {
        owner.rollback(jdbc -> {
            seed(jdbc);
            fixture(jdbc, """
                insert into chat.conversation(id,workspace_id,kind,created_by,member_count,user_low,user_high,name)
                select uuidv7(),case when kind='DIRECT' then uuidv7() else workspace_id end,kind,created_by,
                       member_count,user_low,user_high,name from chat.conversation where workspace_id=:org
                """).update();
            rejects(jdbc, """
                insert into chat.conversation(id,workspace_id,kind,created_by,member_count,user_low,user_high)
                select uuidv7(),workspace_id,kind,created_by,member_count,user_low,user_high
                from chat.conversation where workspace_id=:org and kind='DIRECT'
                """, "conversation_direct_pair_key");
        });
    }

    @Test
    @DisplayName("GRP-24: only empty groups can close and only one creator can be active")
    void onlyOneActiveCreatorAndOnlyEmptyGroupsCanClose() {
        owner.rollback(jdbc -> {
            seed(jdbc);
            fixture(
                            jdbc,
                            "update chat.conversation_member set status='ENDED',ended_at=now(),end_reason='LEFT_WORKSPACE',ended_by=null where workspace_id=:org")
                    .update();
            fixture(
                            jdbc,
                            "update chat.conversation set status='CLOSED',member_count=0,closed_at=now() where workspace_id=:org and kind='GROUP'")
                    .update();
            fixture(
                            jdbc,
                            "update chat.conversation set status='ACTIVE',member_count=1,closed_at=null where workspace_id=:org and kind='GROUP'")
                    .update();
            String add = """
                insert into chat.conversation_member(conversation_id,workspace_id,user_id,role)
                select id,workspace_id,uuidv7(),'CREATOR' from chat.conversation where workspace_id=:org and kind='GROUP'
                """;
            fixture(jdbc, add).update();
            rejects(jdbc, add, "conversation_member_creator_key");
        });
    }

    @Test
    @DisplayName("CHT-07: retries are unique per conversation and sender")
    void retryKeyIsScopedToSenderAndConversation() {
        owner.rollback(jdbc -> {
            seed(jdbc);
            fixture(jdbc, """
                insert into chat.message(conversation_id,workspace_id,seq,id,kind,sender_id,client_msg_id,body)
                select c.id,c.workspace_id,3,uuidv7(),'USER',coalesce(c.user_high,m.sender_id),m.client_msg_id,'ok'
                from chat.conversation c join chat.message m using (workspace_id) where workspace_id=:org and m.kind='USER'
                """).update();
            // The error reports the physical partition index. Follow its parent to the logical key.
            String index = fixture(jdbc, """
                select i.inhrelid::regclass::text from chat.message m
                join pg_index x on x.indrelid=m.tableoid join pg_inherits i on i.inhrelid=x.indexrelid
                where m.workspace_id=:org and i.inhparent='chat.message_client_msg_key'::regclass and m.kind='USER' and m.seq=1
                """).query(String.class).single();
            rejects(jdbc, """
                insert into chat.message(conversation_id,workspace_id,seq,id,kind,sender_id,client_msg_id,body)
                select conversation_id,workspace_id,4,uuidv7(),kind,sender_id,client_msg_id,'retry'
                from chat.message where workspace_id=:org and kind='USER' and seq=1
                """, index.substring(index.lastIndexOf('.') + 1));
        });
    }

    @ParameterizedTest
    @ValueSource(strings = {"conversation_member", "message"})
    @DisplayName("NFR-10: even the owner cannot move child rows to a different organization")
    void compositeForeignKeys(String table) {
        owner.rollback(jdbc -> {
            seed(jdbc);
            rejects(
                    jdbc,
                    "update chat." + table + " set workspace_id=uuidv7() where workspace_id=:org",
                    table + "_conversation_fkey");
        });
    }

    @Test
    void statusChecksArePresentAlongsideTheStricterStateChecks() {
        // Invalid statuses also violate the alphabetically earlier closure and exit checks.
        owner.rollback(jdbc -> assertThat(jdbc.sql("""
                select conname from pg_constraint where connamespace='chat'::regnamespace
                and contype='c' and convalidated and conname in ('conversation_status_check','conversation_member_status_check')
                """).query(String.class).list())
                .containsExactlyInAnyOrder("conversation_status_check", "conversation_member_status_check"));
    }

    @Test
    void migrationsAndHashBounds() {
        owner.rollback(jdbc -> {
            assertThat(jdbc.sql("""
                select version from platform.flyway_schema_history
                where success and installed_by='comms_owner' and version in ('12','13','14') order by installed_rank
                """).query(String.class).list()).containsExactly("12", "13", "14");
            assertThat(jdbc.sql("""
                select pg_get_partkeydef('chat.message'::regclass)
                """).query(String.class).single()).isEqualTo("HASH (conversation_id)");
            assertThat(jdbc.sql("""
                select relname || ' ' || pg_get_expr(relpartbound,oid) from pg_class
                join pg_inherits on inhrelid=pg_class.oid where inhparent='chat.message'::regclass order by relname
                """).query(String.class).list())
                    .containsExactlyElementsOf(IntStream.range(0, 16)
                            .mapToObj(i -> "message_p%02d FOR VALUES WITH (modulus 16, remainder %d)".formatted(i, i))
                            .toList());
        });
    }

    @Test
    void indexesCoverLookupsAndUniqueness() {
        owner.rollback(jdbc -> {
            assertThat(jdbc.sql("""
                select indexname || ' ' || split_part(indexdef,' USING ',2)
                from pg_indexes where schemaname='chat' and tablename in ('conversation','conversation_member','message')
                """).query(String.class).list())
                    .containsExactlyInAnyOrder(
                            "conversation_pkey btree (id)",
                            "conversation_id_workspace_id_key btree (id, workspace_id)",
                            "conversation_direct_pair_key btree (workspace_id, user_low, user_high) WHERE (kind = 'DIRECT'::text)",
                            "conversation_closed_at_idx btree (closed_at) WHERE (status = 'CLOSED'::text)",
                            "conversation_member_pkey btree (conversation_id, user_id)",
                            "conversation_member_active_user_idx btree (workspace_id, user_id) WHERE (status = 'ACTIVE'::text)",
                            "conversation_member_creator_key btree (conversation_id) WHERE ((role = 'CREATOR'::text) AND (status = 'ACTIVE'::text))",
                            "message_workspace_created_idx btree (workspace_id, created_at, id) WHERE (kind = 'USER'::text)",
                            "message_pkey btree (conversation_id, seq)",
                            "message_conversation_id_id_key btree (conversation_id, id)",
                            "message_client_msg_key btree (conversation_id, sender_id, client_msg_id)");
            assertThat(jdbc.sql("""
                select tablename from pg_indexes where schemaname='chat' and tablename like 'message_p%'
                group by tablename having array_agg(split_part(indexdef,' USING ',2) order by split_part(indexdef,' USING ',2))
                = array['btree (conversation_id, id)','btree (conversation_id, sender_id, client_msg_id)','btree (conversation_id, seq)',
                        'btree (workspace_id, created_at, id) WHERE (kind = ''USER''::text)']
                and array_agg(indexdef like 'CREATE UNIQUE INDEX %' order by split_part(indexdef,' USING ',2))
                    = array[true, true, true, false]
                """).query(String.class).list()).hasSize(16);
        });
    }

    @Test
    @DisplayName("NFR-10: only scoped parent access is granted to the application")
    void ownerAndApplicationPrivileges() {
        owner.rollback(jdbc -> {
            assertThat(jdbc.sql("select rolsuper or rolbypassrls from pg_roles where rolname='comms_app'")
                            .query(Boolean.class)
                            .single())
                    .isFalse();
            assertThat(jdbc.sql("""
                select relname from pg_class where relnamespace='chat'::regnamespace and relkind in ('r','p')
                and relowner='comms_owner'::regrole and relrowsecurity and not relforcerowsecurity
                """).query(String.class).list()).hasSize(19);
            var parents = List.of("conversation", "conversation_member", "message");
            assertThat(jdbc.sql("""
                select relname || ' ' || string_agg(privilege,',' order by privilege)
                from pg_class cross join unnest(array['SELECT','INSERT','UPDATE','DELETE','TRUNCATE',
                    'REFERENCES','TRIGGER','MAINTAIN']) privilege
                where relnamespace='chat'::regnamespace and relkind in ('r','p')
                and has_table_privilege('comms_app',oid,privilege) group by relname
                """).query(String.class).list())
                    .containsExactlyInAnyOrderElementsOf(parents.stream()
                            .map(t -> t + " INSERT,SELECT,UPDATE")
                            .toList());
            String expression =
                    "(workspace_id = (NULLIF(current_setting('comms.workspace_id'::text, true), ''::text))::uuid)";
            assertThat(jdbc.sql("""
                select tablename || ' ' || policyname || ' ' || cmd || ' ' || roles::text || ' ' ||
                       coalesce(qual,'') || ' ' || coalesce(with_check,'')
                from pg_policies where schemaname='chat'
                """).query(String.class).list())
                    .containsExactlyInAnyOrderElementsOf(parents.stream()
                            .map(t -> t + " " + t + "_workspace_isolation ALL {comms_app} " + expression + " "
                                    + expression)
                            .toList());
        });
    }
}
