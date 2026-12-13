package com.lalo.identity.internal.store;

import com.lalo.shared.NotTenantScoped;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

@Repository
@NotTenantScoped(reason = "Partition maintenance covers all organizations.")
public class AuditPartitions {
    private final JdbcClient jdbc;

    AuditPartitions(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    public int ensure() {
        return jdbc.sql("select iam.ensure_security_audit_partitions()")
                .query(Integer.class)
                .single();
    }

    public int dropExpired() {
        return jdbc.sql("select iam.drop_expired_security_audit_partitions()")
                .query(Integer.class)
                .single();
    }
    // Compare actual bounds and expected instants in the same session time zone. Stop at the first gap.
    public int ahead() {
        return jdbc.sql("""
                with bounds as (
                 select pg_get_expr(c.relpartbound,c.oid) as actual
                 from pg_inherits h join pg_class c on c.oid=h.inhrelid
                 where h.inhparent='iam.security_audit_log'::regclass and not h.inhdetachpending
                   and c.relnamespace='iam'::regnamespace and c.relkind='r'
                ), months as (
                 select n, date_trunc('month',now() at time zone 'UTC') + make_interval(months => n) as start_at
                 from generate_series(0,(select count(*)::int from bounds)) n
                )
                select greatest(0,min(n)-1)
                from months where not exists (
                 select from bounds where actual=format('FOR VALUES FROM (%L) TO (%L)',
                 start_at at time zone 'UTC',(start_at + interval '1 month') at time zone 'UTC'))
                """).query(Integer.class).single();
    }
}
