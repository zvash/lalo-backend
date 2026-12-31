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

    private boolean holding;

    public void holdExit(boolean active) {
        holding = active;
    }

    public void drain() {
        if (holding) {
            await().atMost(Duration.ofSeconds(15))
                    .until(() -> db.sql("""
    select count(*)=1 and bool_and(listener_id='chat.workspace-exit' and status='FAILED')
    from modulith.event_publication where completion_date is null
    """).query(Boolean.class).single());
            return;
        }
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
union all select 'organization_member',m::text from org.organization_member m
union all select 'workspace',w::text from org.workspace w
union all select 'workspace_member',m::text from org.workspace_member m
union all select 'workspace_handle',h::text from org.workspace_handle h
union all select 'user_group',g::text from org.user_group g
union all select 'user_group_member',m::text from org.user_group_member m
union all select 'invitation_workspace',i::text from org.invitation_workspace i
union all select 'invitation',i::text from org.invitation i
union all select 'conversation',c::text from chat.conversation c
union all select 'conversation_member',cm::text from chat.conversation_member cm
union all select 'message',msg::text from chat.message msg
union all select 'audit',a::text from iam.security_audit_log a where a.org_id is not null
union all select 'email',e::text from notify.email_log e
union all select 'profile',case when user_id::text=? then (to_jsonb(p)-'full_name'-'updated_at')::text else p::text end from org.user_profile p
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
                select 'conversation' label,c::text data from chat.conversation c where workspace_id=:org
                union all select 'conversation_member',m::text from chat.conversation_member m where workspace_id=:org
                union all select 'message',msg::text from chat.message msg where workspace_id=:org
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
}
