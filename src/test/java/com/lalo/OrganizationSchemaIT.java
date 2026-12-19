package com.lalo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.assertj.core.api.ThrowableAssert.ThrowingCallable;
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
class OrganizationSchemaIT {

    @MockitoBean
    JwtDecoder jwtDecoder;

    @Autowired
    JdbcClient jdbc;

    @ParameterizedTest
    @ValueSource(strings = {"org.organization", "org.membership"})
    void flywayOwnsTableAndAppCanOnlySelectInsertAndUpdate(String table) {
        assertThat(jdbc.sql("select pg_get_userbyid(relowner) from pg_class where oid = ?::regclass")
                        .param(table)
                        .query(String.class)
                        .single())
                .isEqualTo("lalo_owner");
        assertThat(jdbc.sql("""
                select privilege from unnest(array['SELECT', 'INSERT', 'UPDATE', 'DELETE',
                    'TRUNCATE', 'REFERENCES', 'TRIGGER', 'MAINTAIN']) as privilege
                where has_table_privilege('lalo_app', ?, privilege)
                """).param(table).query(String.class).list())
                .containsExactlyInAnyOrder("SELECT", "INSERT", "UPDATE");
    }

    @Test
    void slugIsUniqueAndCaseInsensitive() {
        profile();
        insert("abc");
        insert("a-1");
        insert("a".repeat(40));
        assertThat(jdbc.sql("select pg_typeof(slug)::text from org.organization where slug='ABC'")
                        .query(String.class)
                        .single())
                .endsWith("citext");
        assertViolation(() -> insert("abc"), "23505", "organization_slug_key");
    }

    void profile() {
        jdbc.sql(
                        "insert into org.user_profile(user_id,email,full_name,display_name,time_zone,locale) values(uuidv7(),'org-schema@example.test','A','A','UTC','en')")
                .update();
    }

    void insert(String slug) {
        jdbc.sql(
                        "insert into org.organization(id,slug,name,created_by) select uuidv7(),?,'A',user_id from org.user_profile where email='org-schema@example.test'")
                .param(slug)
                .update();
    }

    @ParameterizedTest
    @ValueSource(
            strings = {"ACME", "a", "-ab", "ab-", "a--b", "ab_c", "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa", "café"})
    void invalidSlug(String slug) {
        profile();
        assertViolation(() -> insert(slug), "23514", "organization_slug_check");
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "delete from org.organization",
                "truncate org.organization cascade",
                "delete from org.membership",
                "truncate org.membership"
            })
    void forbidden(String sql) {
        assertThatThrownBy(() -> jdbc.sql(sql).update())
                .rootCause()
                .isInstanceOfSatisfying(
                        PSQLException.class, e -> assertThat(e.getSQLState()).isEqualTo("42501"));
    }

    @ParameterizedTest
    @org.junit.jupiter.params.provider.CsvSource(
            delimiter = '|',
            value = {
                "23514|membership_username_check|username='ab'",
                "23514|membership_username_check|username='aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa'",
                "23514|membership_username_check|username='-ab'",
                "23514|membership_username_check|username='ab-'",
                "23514|membership_username_check|username='a..b'",
                "23514|membership_username_check|username='ABC'",
                "23514|membership_username_check|username='café'",
                "23514|membership_username_check|username='a b'",
                "23514|membership_nickname_check|nickname='a'",
                "23514|membership_nickname_check|nickname=repeat('a',101)",
                "23514|membership_ended_check|ended_at=now()",
                "23514|membership_left_check|status='LEFT',ended_at=now()",
                "23514|membership_left_check|status='LEFT',ended_at=now(),ended_by=uuidv7()",
                "23514|membership_ended_check|status='REMOVED'",
                "23503|membership_org_id_fkey|org_id=uuidv7()",
                "23503|membership_user_id_fkey|user_id=uuidv7()"
            })
    void membership(String state, String constraint, String change) {
        profile();
        insert("abc");
        jdbc.sql(
                        "insert into org.membership(org_id,user_id,role,username) select id,created_by,'OWNER','owner' from org.organization where slug='abc'")
                .update();
        assertViolation(
                () -> jdbc.sql("update org.membership set " + change
                                + " where org_id=(select id from org.organization where slug='abc')")
                        .update(),
                state,
                constraint);
    }

    @Test
    void requiresDeletionTime() {
        profile();
        insert("abc");
        assertViolation(
                () -> jdbc.sql("update org.organization set status='DELETING' where slug='abc'")
                        .update(),
                "23514",
                "organization_deleted_at_check");
    }

    private static void assertViolation(ThrowingCallable action, String state, String constraint) {
        assertThatThrownBy(action)
                .isInstanceOf(DataIntegrityViolationException.class)
                .rootCause()
                .isInstanceOfSatisfying(PSQLException.class, error -> {
                    assertThat(error.getSQLState()).isEqualTo(state);
                    assertThat(error.getServerErrorMessage().getConstraint()).isEqualTo(constraint);
                });
    }

    @Test
    void namesAcrossOrganizations() {
        profile();
        insert("abc");
        insert("def");
        jdbc.sql(
                        "insert into org.membership(org_id,user_id,role,username) select id,created_by,'OWNER','abc' from org.organization where slug in ('abc','def')")
                .update();
        for (String name : java.util.List.of("abc", "a.b-c_d", "a".repeat(32), "member-123456", "deleted-12345678")) {
            for (String nickname : java.util.List.of("😀آ", "😀".repeat(100))) {
                assertThat(jdbc.sql(
                                        "update org.membership set username=?,nickname=? where org_id in (select id from org.organization where slug in ('abc','def'))")
                                .params(name, nickname)
                                .update())
                        .isEqualTo(2);
            }
        }
    }

    @ParameterizedTest
    @ValueSource(strings = {"ACTIVE", "LEFT", "REMOVED"})
    void reservation(String status) {
        profile();
        insert("abc");
        jdbc.sql(
                        "insert into org.membership(org_id,user_id,role,username,status,ended_at,ended_by) select id,created_by,'OWNER','abc',?,case when ?='ACTIVE' then null else now() end,case when ?='ACTIVE' then null else created_by end from org.organization where slug='abc'")
                .params(status, status, status)
                .update();
        assertThat(jdbc.sql(
                                "select count(*) from org.membership where username='ABC' and org_id=(select id from org.organization where slug='abc')")
                        .query(Integer.class)
                        .single())
                .isOne();
        assertViolation(() -> jdbc.sql("""
with profile as (insert into org.user_profile(user_id,email,full_name,display_name,time_zone,locale) values(uuidv7(),'duplicate@example.test','A','A','UTC','en') returning user_id)
insert into org.membership(org_id,user_id,role,username) select id,user_id,'MEMBER','abc' from org.organization cross join profile where slug='abc'
""").update(), "23505", "membership_org_id_username_key");
    }
}
