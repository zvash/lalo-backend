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
class ProfileSchemaIT {

    @MockitoBean
    JwtDecoder jwtDecoder;

    @Autowired
    JdbcClient jdbc;

    @ParameterizedTest
    @ValueSource(strings = {"iam.identity_link", "org.user_profile"})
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
    void profileEmailsAreUniqueRegardlessOfCase() {
        insertProfile("Ana@x.test", "Ana");
        assertViolation(() -> insertProfile("ana@x.test", "Another Ana"), "23505", "user_profile_email_key");
    }

    @Test
    void onlyOneLinkPerIssuerAndSubject() {
        insertLink("issuer");
        insertLink("another-issuer");
        assertViolation(() -> insertLink("issuer"), "23505", "identity_link_issuer_subject_key");
    }

    @Test
    void linksCompareVerifiedAddressesWithoutCase() {
        insertLink("issuer");
        assertThat(jdbc.sql("""
                select email = cast('ana@x.test' as public.citext) from iam.identity_link
                where issuer = 'issuer' and subject = 'ana'
                """).query(Boolean.class).single()).isTrue();
    }

    @Test
    void fullNameLimitCountsCodePoints() {
        insertProfile("ana@x.test", "😀".repeat(100));
        assertViolation(() -> insertProfile("bob@x.test", "😀".repeat(101)), "23514", "user_profile_full_name_check");
    }

    @Test
    void linkRejectsUnknownStatus() {
        insertLink("issuer");
        assertViolation(
                () -> jdbc.sql(
                                "update iam.identity_link set status = 'UNKNOWN' where issuer = 'issuer' and subject = 'ana'")
                        .update(),
                "23514",
                "identity_link_status_check");
    }

    @Test
    void profileRejectsUnknownStatus() {
        insertProfile("ana@x.test", "Ana");
        assertViolation(
                () -> jdbc.sql("update org.user_profile set status = 'UNKNOWN' where email = 'ana@x.test'")
                        .update(),
                "23514",
                "user_profile_status_check");
    }

    private void insertLink(String issuer) {
        jdbc.sql("""
                insert into iam.identity_link (user_id, issuer, subject, email, email_token_iat)
                values (uuidv7(), ?, 'ana', 'Ana@x.test', now())
                """).param(issuer).update();
    }

    private void insertProfile(String email, String name) {
        jdbc.sql("""
                insert into org.user_profile (user_id, email, full_name, display_name, time_zone, locale)
                values (uuidv7(), ?, ?, 'Ana', 'UTC', 'en')
                """).param(email).param(name).update();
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
}
