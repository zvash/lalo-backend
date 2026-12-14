package com.lalo.notifications.internal.store;

import com.lalo.shared.*;
import java.util.*;
import org.jspecify.annotations.Nullable;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.*;

@Repository
public class EmailLogRepository {
    public enum Outcome {
        SENT,
        SKIPPED
    }

    private final JdbcClient jdbc;
    private final UuidV7 ids;

    EmailLogRepository(JdbcClient jdbc, UuidV7 ids) {
        this.jdbc = jdbc;
        this.ids = ids;
    }
    /** Wins the operation key: a new row, or a FAILED row again. Empty when the key is SENT or SKIPPED (TRD 8.2). */
    public Optional<UUID> claim(OrgId org, String key, String template) {
        var result = jdbc.sql("""
            insert into notify.email_log (id, org_id, dedupe_key, template, status, attempts)
            values (:id, :org, :key, :template, 'SENDING', 1)
            on conflict (dedupe_key) do update
               set status = 'SENDING', attempts = email_log.attempts + 1, last_error = null
               where email_log.org_id = excluded.org_id and email_log.status = 'FAILED'
            returning id
            """)
                .param("id", ids.generateId())
                .param("org", org.value())
                .param("key", key)
                .param("template", template)
                .query(UUID.class)
                .optional();
        if (result.isEmpty()
                && !jdbc.sql(
                                "select exists(select 1 from notify.email_log where org_id=? and dedupe_key=? and template=? and status in ('SENT','SKIPPED'))")
                        .params(org.value(), key, template)
                        .query(Boolean.class)
                        .single()) throw new IllegalStateException("Conflicting mail operation");
        return result;
    }

    public void finish(OrgId org, UUID id, Outcome outcome) {
        if (jdbc.sql("""
 update notify.email_log set status=?,sent_at=case when ? then clock_timestamp() end
 where org_id=? and id=? and status='SENDING'
 """)
                        .params(outcome.name(), outcome == Outcome.SENT, org.value(), id)
                        .update()
                != 1) throw new IllegalStateException();
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW, timeout = 3)
    public void recordFailure(OrgId org, String key, String template, @Nullable String errorType) {
        jdbc.sql("""
 insert into notify.email_log(id,org_id,dedupe_key,template,status,last_error)
 values(?,?,?,?,'FAILED',?)
 on conflict(dedupe_key) do update set attempts=email_log.attempts+1,last_error=excluded.last_error
 where email_log.org_id=excluded.org_id and email_log.status='FAILED'
 """)
                .params(ids.generateId(), org.value(), key, template, errorType)
                .update();
    }
}
