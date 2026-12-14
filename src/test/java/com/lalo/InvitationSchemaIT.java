package com.lalo;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

@SpringBootTest
@Import(PostgresTestConfiguration.class)
class InvitationSchemaIT {

    @MockitoBean
    JwtDecoder jwtDecoder;

    @Autowired
    JdbcClient jdbc;

    @Test
    void appPrivileges() {
        for (String table : java.util.List.of("org.invitation", "notify.email_log")) {
            assertThat(jdbc.sql(
                                    "select privilege_type from information_schema.role_table_grants where grantee='lalo_app' and table_schema||'.'||table_name=?")
                            .param(table)
                            .query(String.class)
                            .list())
                    .containsExactlyInAnyOrder("SELECT", "INSERT", "UPDATE");
            rejects("42501", "delete from " + table + " where false");
            rejects("42501", "truncate " + table);
        }
    }

    @Test
    void invitationIntegrity() {
        var user = java.util.UUID.randomUUID();
        jdbc.sql(
                        "insert into org.user_profile(user_id,email,full_name,display_name,time_zone,locale) values(?,?,'Test','Test','UTC','en')")
                .params(user, user + "@example.org")
                .update();
        var insert =
                "insert into org.invitation(id,org_id,email,role,invited_by,expires_at) values(uuidv7(),?,'a@example.org','MEMBER',?,now()+interval '168 hours')";
        for (int i = 0; i < 2; i++) {
            var org = java.util.UUID.randomUUID();
            jdbc.sql("insert into org.organization(id,slug,name,created_by) values(?,?,'Test',?)")
                    .params(org, org.toString(), user)
                    .update();
            jdbc.sql(insert).params(org, user).update();
            if (i == 1) break;
            rejects("23505", insert, org, user).hasMessageContaining("invitation_pending_email_key");
            rejects("23503", insert, java.util.UUID.randomUUID(), user);
            rejects("23503", insert.replace("a@example", "b@example"), org, java.util.UUID.randomUUID());
            for (var change : java.util.List.of(
                    "status='BAD'",
                    "role='OWNER'",
                    "accepted_at=now()",
                    "accepted_by=invited_by",
                    "ended_at=now()",
                    "status='REVOKED'",
                    "status='ACCEPTED'",
                    "email='A@example.org'",
                    "expires_at=now()",
                    "token_hash='x'",
                    "send_number=6")) {
                rejects("23514", "update org.invitation set " + change + " where org_id=?", org);
            }
            for (var change : java.util.List.of(
                    "status='EXPIRED',ended_at=now()",
                    "status='REVOKED',ended_at=now()",
                    "status='ACCEPTED',accepted_at=now(),accepted_by=invited_by")) {
                jdbc.sql("update org.invitation set " + change + " where org_id=? and status='PENDING'")
                        .param(org)
                        .update();
                jdbc.sql(insert).params(org, user).update();
            }
            jdbc.sql(
                            "update org.invitation set token_hash=sha256(uuid_send(org_id)) where org_id=? and status='PENDING'")
                    .param(org)
                    .update();
            rejects(
                    "23505",
                    "update org.invitation set token_hash=sha256(uuid_send(org_id)) where org_id=? and status='ACCEPTED'",
                    org);
        }
    }

    @Test
    void deliveryIntegrity() {
        String key = "invitation:" + java.util.UUID.randomUUID() + ":1";
        String insert =
                "insert into notify.email_log(id,org_id,dedupe_key,template,status) values(uuidv7(),uuidv7(),?,'INVITATION','SENDING')";
        jdbc.sql(insert).param(key).update();
        rejects("23505", insert, key);
        rejects("23514", insert, key.toUpperCase(java.util.Locale.ROOT));
        for (var change : java.util.List.of("status='SENT'", "last_error='a b'", "last_error='a@b'")) {
            rejects("23514", "update notify.email_log set " + change + " where dedupe_key=?", key);
        }
    }

    private org.assertj.core.api.AbstractThrowableAssert<?, ? extends Throwable> rejects(
            String state, String sql, Object... args) {
        return org.assertj.core.api.Assertions.assertThatThrownBy(
                        () -> jdbc.sql(sql).params(args).update())
                .rootCause()
                .isInstanceOfSatisfying(java.sql.SQLException.class, e -> assertThat(e.getSQLState())
                        .isEqualTo(state));
    }
}
