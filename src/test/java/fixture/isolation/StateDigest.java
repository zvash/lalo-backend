package fixture.isolation;

import static org.awaitility.Awaitility.await;

import fixture.db.OwnerJdbc;
import fixture.mail.ControlledMailSender;
import java.time.Duration;
import java.util.*;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.testcontainers.postgresql.PostgreSQLContainer;

public final class StateDigest {
    final JdbcClient db;
    final ControlledMailSender mail;

    public StateDigest(PostgreSQLContainer postgres, ControlledMailSender mail) {
        db = new OwnerJdbc(postgres).client();
        this.mail = mail;
    }

    public void drain() {
        await().atMost(Duration.ofSeconds(15))
                .until(() -> db.sql("select count(*) from modulith.event_publication where completion_date is null")
                                .query(Long.class)
                                .single()
                        == 0);
    }
    // Each context owns the entire database. Include new rows even if they name neither tenant.
    public Map<String, String> snapshot(String editedUser) {
        var result = new TreeMap<String, String>();
        db.sql("""
select label, md5(string_agg(data, '|' order by data)) from (
select 'organization' label,o::text data from org.organization o
union all select 'membership',m::text from org.membership m
union all select 'invitation',i::text from org.invitation i
union all select 'conversation',c::text from chat.conversation c
union all select 'conversation_member',cm::text from chat.conversation_member cm
union all select 'message',msg::text from chat.message msg
union all select 'audit',a::text from iam.security_audit_log a where a.org_id is not null
union all select 'email',e::text from notify.email_log e
union all select 'profile',case when user_id::text=? then (to_jsonb(p)-'display_name'-'updated_at')::text else p::text end from org.user_profile p
) rows group by label
""")
                .param(editedUser)
                .query((rs, i) -> result.put(rs.getString(1), rs.getString(2)))
                .list();
        result.put("mail", String.valueOf(mail.sends()));
        return result;
    }

    public Map<String, String> chat(UUID org) {
        var result = new TreeMap<String, String>();
        db.sql("""
                select label, md5(string_agg(data, '|' order by data)) from (
                select 'conversation' label,c::text data from chat.conversation c where org_id=:org
                union all select 'conversation_member',m::text from chat.conversation_member m where org_id=:org
                union all select 'message',msg::text from chat.message msg where org_id=:org
                ) rows group by label
                """)
                .param("org", org)
                .query((rs, i) -> result.put(rs.getString(1), rs.getString(2)))
                .list();
        return result;
    }

    public void verify(Map<String, String> before, String editedUser) {
        var after = snapshot(editedUser);
        var labels = new TreeSet<>(before.keySet());
        labels.addAll(after.keySet());
        labels.removeIf(k -> Objects.equals(before.get(k), after.get(k)));
        if (!labels.isEmpty()) throw new AssertionError("Changed " + labels);
    }

    public void end(UUID group, String actor, String user, boolean close) {
        db.sql(
                        "update chat.conversation_member set status='ENDED',ended_by=?,ended_at=now(),end_reason=? where conversation_id=? and user_id=?")
                .params(
                        UUID.fromString(actor),
                        actor.equals(user) ? "LEFT" : "REMOVED_BY_CREATOR",
                        group,
                        UUID.fromString(user))
                .update();
        db.sql(
                        "update chat.conversation set member_count=member_count-1,status=case when ? then 'CLOSED' else status end,closed_at=case when ? then now() end where id=?")
                .params(close, close, group)
                .update();
    }
}
