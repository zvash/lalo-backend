package com.lalo.identity.internal.store;

import com.lalo.shared.NotTenantScoped;
import com.lalo.shared.UserId;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Collection;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
@NotTenantScoped(reason = "Identity links belong to accounts across organizations.")
public class IdentityLinkRepository {
    private final JdbcClient jdbc;

    IdentityLinkRepository(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public record Link(
            UserId userId,
            String email,
            Instant emailTokenIat,
            long emailVersion,
            String status,
            boolean sameEmail,
            boolean touchDue) {
        @Override
        public String toString() {
            return "Link[userId=" + userId.value() + "]";
        }
    }

    public Set<UserId> activeUsers(Collection<UserId> users) {
        return Set.copyOf(jdbc.sql("""
                select user_id from iam.identity_link where user_id = any(:ids) and status = 'ACTIVE'
                """)
                .param("ids", users.stream().map(UserId::value).toArray(UUID[]::new))
                .query((rs, n) -> new UserId(rs.getObject(1, UUID.class)))
                .list());
    }

    public Optional<UserId> existingUser(String issuer, String subject) {
        return jdbc.sql("select user_id from iam.identity_link where issuer=? and subject=?")
                .params(issuer, subject)
                .query(UUID.class)
                .optional()
                .map(UserId::new);
    }

    public Optional<Link> find(String issuer, String subject, String email) {
        return find(issuer, subject, email, false);
    }

    public Link lock(String issuer, String subject, String email) {
        return find(issuer, subject, email, true).orElseThrow();
    }

    private Optional<Link> find(String issuer, String subject, String email, boolean lock) {
        return jdbc.sql("""
                    select user_id, email, email_token_iat, email_version, status,
                           email = cast(? as public.citext) as same_email,
                           last_seen_at <= now() - interval '1 hour' as touch_due
                    from iam.identity_link where issuer = ? and subject = ?
                    """ + (lock ? " for update" : ""))
                .params(email, issuer, subject)
                .query((rs, row) -> new Link(
                        new UserId(rs.getObject("user_id", UUID.class)),
                        rs.getString("email"),
                        rs.getTimestamp("email_token_iat").toInstant(),
                        rs.getLong("email_version"),
                        rs.getString("status"),
                        rs.getBoolean("same_email"),
                        rs.getBoolean("touch_due")))
                .optional();
    }

    public boolean insert(UserId id, String issuer, String subject, String email, Instant issuedAt) {
        return jdbc.sql("""
                    insert into iam.identity_link (user_id,issuer,subject,email,email_token_iat)
                    values (?, ?, ?, ?, ?)
                    on conflict (issuer, subject) do nothing
                    """)
                        .params(id.value(), issuer, subject, email, issuedAt.atOffset(ZoneOffset.UTC))
                        .update()
                == 1;
    }

    public record AcceptedEmail(String email, long version) {
        @Override
        public String toString() {
            return "AcceptedEmail[version=" + version + "]";
        }
    }

    public AcceptedEmail advanceEmail(UserId id, String email, Instant issuedAt) {
        return jdbc.sql("""
                update iam.identity_link
                set email_token_iat = :iat,
                    email = case when email <> cast(:email as public.citext) then :email else email end,
                    email_version = email_version + case when email <> cast(:email as public.citext) then 1 else 0 end
                where user_id = :id and status = 'ACTIVE' and email_token_iat < :iat
                returning email, email_version
                """)
                .param("id", id.value())
                .param("email", email)
                .param("iat", issuedAt.atOffset(ZoneOffset.UTC))
                .query((rs, row) -> new AcceptedEmail(rs.getString(1), rs.getLong(2)))
                .single();
    }

    public boolean touch(UserId id) {
        return jdbc.sql("""
                    update iam.identity_link set last_seen_at = now()
                    where user_id = ? and status = 'ACTIVE' and last_seen_at <= now() - interval '1 hour'
                    """).param(id.value()).update() == 1;
    }
}
