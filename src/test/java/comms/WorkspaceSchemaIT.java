package comms;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.postgresql.util.PSQLException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@Import(PostgresTestConfiguration.class)
@Transactional
class WorkspaceSchemaIT {

    @MockitoBean
    JwtDecoder jwtDecoder;

    @Autowired
    JdbcClient jdbc;

    private static void assertViolation(ThrowingCallable action, String state, String constraint) {
        assertThatThrownBy(action)
                .isInstanceOf(DataIntegrityViolationException.class)
                .rootCause()
                .isInstanceOfSatisfying(PSQLException.class, error -> {
                    assertThat(error.getSQLState()).isEqualTo(state);
                    assertThat(error.getServerErrorMessage().getConstraint()).isEqualTo(constraint);
                });
    }

    @BeforeEach
    void setup() {
        jdbc.sql(
                        "insert into org.user_profile(user_id,email,full_name,time_zone,locale) values(uuidv7(),'workspace-schema@example.test','A','UTC','en')")
                .update();
        jdbc.sql(
                        "insert into org.organization(id,slug,name,created_by) select uuidv7(),s,s,user_id from org.user_profile cross join unnest(array['ws-one','ws-two']) s where email='workspace-schema@example.test'")
                .update();
        jdbc.sql(
                        "insert into org.organization_member(org_id,user_id,role) select id,created_by,'OWNER' from org.organization where slug in ('ws-one','ws-two')")
                .update();
        jdbc.sql(
                        "insert into org.workspace(id,org_id,slug,name,created_by) select uuidv7(),id,slug,name,created_by from org.organization where slug in ('ws-one','ws-two')")
                .update();
        jdbc.sql(
                        "insert into org.workspace_handle(workspace_id,handle,kind,target_id) select id,'abc','USER',created_by from org.workspace where slug in ('ws-one','ws-two')")
                .update();
        jdbc.sql(
                        "insert into org.workspace_member(workspace_id,org_id,user_id,role,username,full_name) select id,org_id,created_by,'ADMIN','abc','A' from org.workspace where slug in ('ws-one','ws-two')")
                .update();
        jdbc.sql("set constraints all immediate").update();
        jdbc.sql("set constraints all deferred").update();
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource(
            delimiter = '|',
            value = {
                "23514|workspace_member_username_check|username='ab'",
                "23514|workspace_member_username_check|username='aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa'",
                "23514|workspace_member_username_check|username='-ab'",
                "23514|workspace_member_username_check|username='ab-'",
                "23514|workspace_member_username_check|username='a..b'",
                "23514|workspace_member_username_check|username='ABC'",
                "23514|workspace_member_username_check|username='café'",
                "23514|workspace_member_username_check|username='a b'",
                "23514|workspace_member_display_name_check|display_name='a'",
                "23514|workspace_member_display_name_check|display_name=repeat('a',101)",
                "23514|workspace_member_username_check|username='1abc'",
                "23514|workspace_member_username_check|username=repeat('a',31)",
                "23514|workspace_member_role_check|role='OWNER'",
                "23514|workspace_member_left_check|status='LEFT',ended_at=now()",
                "23514|workspace_member_ended_check|ended_by=user_id",
                "23503|workspace_member_workspace_fkey|org_id=(select org_id from org.workspace where slug='ws-two')",
                "23503|workspace_member_organization_member_fkey|user_id=uuidv7()"
            })
    void invalidMember(String state, String constraint, String change) {
        assertViolation(
                () -> jdbc.sql("update org.workspace_member set " + change
                                + " where workspace_id=(select id from org.workspace where slug='ws-one')")
                        .update(),
                state,
                constraint);
    }

    @Test
    void eachMemberNeedsAUsername() {
        assertThat(jdbc.sql(
                                "select conname from pg_constraint where conrelid='org.workspace_member'::regclass and contype='n'")
                        .query(String.class)
                        .list())
                .contains("workspace_member_username_nn");
        assertThatThrownBy(() -> jdbc.sql(
                                "update org.workspace_member set username=null where workspace_id=(select id from org.workspace where slug='ws-one')")
                        .update())
                .rootCause()
                .isInstanceOfSatisfying(PSQLException.class, e -> {
                    assertThat(e.getSQLState()).isEqualTo("23502");
                    assertThat(e.getServerErrorMessage().getColumn()).isEqualTo("username");
                });
    }

    @Test
    void namesAcrossOrganizations() {
        for (String name : java.util.List.of("abc", "a.b-c_d", "a".repeat(30), "member-123456", "deleted-12345678")) {
            jdbc.sql(
                            "update org.workspace_handle set handle=? where workspace_id in (select id from org.workspace where slug in ('ws-one','ws-two'))")
                    .param(name)
                    .update();
            for (String display : java.util.List.of("😀آ", "😀".repeat(100))) {
                assertThat(jdbc.sql(
                                        "update org.workspace_member set username=?,display_name=? where workspace_id in (select id from org.workspace where slug in ('ws-one','ws-two'))")
                                .params(name, display)
                                .update())
                        .isEqualTo(2);
            }
            jdbc.sql("set constraints all immediate").update();
            jdbc.sql("set constraints all deferred").update();
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"ACTIVE", "LEFT", "REMOVED"})
    void reservation(String status) {
        jdbc.sql(
                        "update org.workspace_member set status=?,ended_at=case when ?='ACTIVE' then null else now() end,ended_by=case when ?='ACTIVE' then null else user_id end where workspace_id=(select id from org.workspace where slug='ws-one')")
                .params(status, status, status)
                .update();
        assertThat(jdbc.sql(
                                "select count(*) from org.workspace_member where username='ABC' and workspace_id=(select id from org.workspace where slug='ws-one')")
                        .query(Integer.class)
                        .single())
                .isOne();
        assertViolation(
                () -> jdbc.sql(
                                "insert into org.workspace_handle(workspace_id,handle,kind,target_id) select id,'abc','USER_GROUP',uuidv7() from org.workspace where slug='ws-one'")
                        .update(),
                "23505",
                "workspace_handle_pkey");
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource(
            delimiter = '|',
            value = {
                "workspace_member_handle_fkey|delete from org.workspace_handle where workspace_id=(select id from org.workspace where slug='ws-one')",
                "workspace_handle_user_fkey|insert into org.workspace_handle(workspace_id,handle,kind,target_id) select id,'bad','USER',created_by from org.workspace where slug='ws-one'",
                "workspace_handle_group_fkey|insert into org.workspace_handle(workspace_id,handle,kind,target_id) select id,'bad','USER_GROUP',uuidv7() from org.workspace where slug='ws-one'",
                "user_group_handle_fkey|insert into org.user_group(id,workspace_id,handle,name,created_by) select uuidv7(),id,'bad','Test',created_by from org.workspace where slug='ws-one'"
            })
    void deferred(String constraint, String sql) {
        jdbc.sql(sql).update();
        assertViolation(() -> jdbc.sql("set constraints all immediate").update(), "23503", constraint);
    }

    @Test
    void invitationCannotCrossOrganizations() {
        jdbc.sql(
                        "insert into org.invitation(id,org_id,email,org_role,invited_by,expires_at) select uuidv7(),org_id,'a@example.test','ADMIN',created_by,now()+interval '168 hours' from org.workspace where slug='ws-one'")
                .update();
        assertViolation(
                () -> jdbc.sql(
                                "insert into org.invitation_workspace select i.id,w.id,i.org_id,'ADMIN' from org.invitation i cross join org.workspace w where w.slug='ws-two' and i.org_id=(select org_id from org.workspace where slug='ws-one')")
                        .update(),
                "23503",
                "invitation_workspace_workspace_fkey");
    }

    @ParameterizedTest
    @ValueSource(strings = {"group", "member"})
    void groupScope(String target) {
        jdbc.sql(
                        "insert into org.user_group(id,workspace_id,handle,name,created_by) select uuidv7(),id,'team','Test',created_by from org.workspace where slug='ws-one'")
                .update();
        jdbc.sql(
                        "insert into org.workspace_handle(workspace_id,handle,kind,target_id) select workspace_id,handle,'USER_GROUP',id from org.user_group where workspace_id=(select id from org.workspace where slug='ws-one')")
                .update();
        jdbc.sql("set constraints all immediate").update();
        assertViolation(
                () -> jdbc.sql(
                                "insert into org.user_group_member(user_group_id,workspace_id,user_id,added_by) select g.id,w.id,case when ? then uuidv7() else w.created_by end,w.created_by from org.user_group g cross join org.workspace w where w.slug=? and g.workspace_id=(select id from org.workspace where slug='ws-one')")
                        .params(target.equals("member"), target.equals("member") ? "ws-one" : "ws-two")
                        .update(),
                "23503",
                "user_group_member_" + target + "_fkey");
    }

    @Test
    void usernameKeyRejectsDuplicateMembersEvenBeforeDeferredChecks() {
        jdbc.sql(
                        "insert into org.user_profile(user_id,email,full_name,time_zone,locale) values(uuidv7(),'duplicate@example.test','A','UTC','en')")
                .update();
        jdbc.sql(
                        "insert into org.organization_member(org_id,user_id,role) select w.org_id,p.user_id,'MEMBER' from org.user_profile p cross join org.workspace w where p.email='duplicate@example.test' and w.slug='ws-one'")
                .update();
        assertViolation(
                () -> jdbc.sql(
                                "insert into org.workspace_member(workspace_id,org_id,user_id,username,full_name,role) select w.id,w.org_id,p.user_id,'abc','A','MEMBER' from org.user_profile p cross join org.workspace w where p.email='duplicate@example.test' and w.slug='ws-one'")
                        .update(),
                "23505",
                "workspace_member_username_key");
    }

    @Test
    void workspaceAuditNeedsAnOrganization() {
        assertViolation(
                () -> jdbc.sql(
                                "insert into iam.security_audit_log(id,workspace_id,action) values(uuidv7(),uuidv7(),'WORKSPACE_CREATED')")
                        .update(),
                "23514",
                "security_audit_log_workspace_check");
    }

    @Test
    void workspaceNameIsCaseInsensitiveWithinOneOrganization() {
        assertViolation(
                () -> jdbc.sql(
                                "insert into org.workspace(id,org_id,slug,name,created_by) select uuidv7(),org_id,'other','WS-ONE',created_by from org.workspace where slug='ws-one'")
                        .update(),
                "23505",
                "workspace_name_key");
    }
}
