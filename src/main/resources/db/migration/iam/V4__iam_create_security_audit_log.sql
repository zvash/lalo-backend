-- TRD 7.2, 7.6 and 12.8. Append-only security events. One partition per UTC month. One year visible, expired months dropped as a unit.
CREATE TABLE iam.security_audit_log
(
    id              UUID        CONSTRAINT security_audit_log_id_nn          NOT NULL,
    occurred_at     TIMESTAMPTZ CONSTRAINT security_audit_log_occurred_at_nn NOT NULL DEFAULT now(),
    actor_user_id   UUID,
    org_id          UUID,
    workspace_id    UUID,
    action          TEXT        CONSTRAINT security_audit_log_action_nn      NOT NULL,
    target_type     TEXT,
    target_id       UUID,
    details         JSONB       CONSTRAINT security_audit_log_details_nn     NOT NULL DEFAULT '{}',
    source_event_id TEXT,       -- realm, stream and stable source ID for imports only
    CONSTRAINT security_audit_log_pkey PRIMARY KEY (id, occurred_at),
    CONSTRAINT security_audit_log_action_check CHECK (action ~ '^[A-Z][A-Z0-9_]{0,63}$'),
    CONSTRAINT security_audit_log_target_type_check CHECK (target_type ~ '^[A-Z][A-Z0-9_]{0,31}$'),
    CONSTRAINT security_audit_log_target_check CHECK ((target_type IS NULL) = (target_id IS NULL)),
    CONSTRAINT security_audit_log_workspace_check CHECK (workspace_id IS NULL OR org_id IS NOT NULL),
    CONSTRAINT security_audit_log_source_check CHECK (source_event_id IS NULL OR org_id IS NULL),
    CONSTRAINT security_audit_log_details_check CHECK (jsonb_typeof(details) = 'object')
) PARTITION BY RANGE (occurred_at);

-- The audit API reads one organization, newest first. Rows without an organization are for operators.
CREATE INDEX security_audit_log_org_time_idx
    ON iam.security_audit_log (org_id, occurred_at DESC, id DESC) WHERE org_id IS NOT NULL;

-- Idempotent import of Keycloak events (one global row per event).
CREATE UNIQUE INDEX security_audit_log_source_event_key
    ON iam.security_audit_log (source_event_id, occurred_at)
    WHERE source_event_id IS NOT NULL;

COMMENT ON TABLE iam.security_audit_log IS 'Append-only security history for accounts and organizations.';
COMMENT ON COLUMN iam.security_audit_log.id IS 'UUIDv7 of this entry.';
COMMENT ON COLUMN iam.security_audit_log.occurred_at IS 'Transaction time or the original Keycloak event time. Determines the UTC partition.';
COMMENT ON COLUMN iam.security_audit_log.actor_user_id IS 'Account that acted, when known.';
COMMENT ON COLUMN iam.security_audit_log.org_id IS 'Organization allowed to read this entry. Global entries have no organization.';
COMMENT ON COLUMN iam.security_audit_log.action IS 'Stable security action code.';
COMMENT ON COLUMN iam.security_audit_log.target_type IS 'Kind of resource affected, when identified.';
COMMENT ON COLUMN iam.security_audit_log.target_id IS 'UUID of the affected resource.';
COMMENT ON COLUMN iam.security_audit_log.details IS 'Approved identifiers and codes for the action.';
COMMENT ON COLUMN iam.security_audit_log.source_event_id IS 'Keycloak realm, stream and event ID for deduplication. Empty for local actions.';
COMMENT ON CONSTRAINT security_audit_log_id_nn ON iam.security_audit_log IS 'Require an entry ID.';
COMMENT ON CONSTRAINT security_audit_log_occurred_at_nn ON iam.security_audit_log IS 'Require a time for partition routing and retention.';
COMMENT ON CONSTRAINT security_audit_log_action_nn ON iam.security_audit_log IS 'Require an action code.';
COMMENT ON CONSTRAINT security_audit_log_details_nn ON iam.security_audit_log IS 'Use an empty object when no details apply.';
COMMENT ON CONSTRAINT security_audit_log_pkey ON iam.security_audit_log IS 'Identify an entry across time partitions.';
COMMENT ON CONSTRAINT security_audit_log_action_check ON iam.security_audit_log IS 'Limit the action to a short uppercase code.';
COMMENT ON CONSTRAINT security_audit_log_target_type_check ON iam.security_audit_log IS 'Use a short uppercase code for the resource kind.';
COMMENT ON CONSTRAINT security_audit_log_target_check ON iam.security_audit_log IS 'Provide both target fields together or neither.';
COMMENT ON CONSTRAINT security_audit_log_source_check ON iam.security_audit_log IS 'Keep imported account events outside all organizations.';
COMMENT ON CONSTRAINT security_audit_log_details_check ON iam.security_audit_log IS 'Keep details in a JSON object.';
COMMENT ON INDEX iam.security_audit_log_pkey IS 'Enforce uniqueness of each ID and event time pair.';
COMMENT ON INDEX iam.security_audit_log_org_time_idx IS 'Read one organization in descending time and ID order.';
COMMENT ON INDEX iam.security_audit_log_source_event_key IS 'Ignore repeated imports of the same event at the same instant.';

COMMENT ON COLUMN iam.security_audit_log.workspace_id IS 'Workspace of the action, when scoped to one workspace.';
COMMENT ON CONSTRAINT security_audit_log_workspace_check ON iam.security_audit_log IS 'Workspace actions require the parent organization.';

CREATE FUNCTION iam.copy_security_audit_comments(part regclass)
RETURNS void LANGUAGE plpgsql
SET search_path = pg_catalog, pg_temp
SET TimeZone = 'UTC'
SET DateStyle = 'ISO, YMD'
SET lock_timeout = '5s'
AS $$
DECLARE
    parent constant regclass := 'iam.security_audit_log'::regclass;
    r record;
BEGIN
    EXECUTE format('COMMENT ON TABLE %s IS %L', part,
        'Security audit entries for one UTC month. ' || obj_description(parent, 'pg_class'));
    FOR r IN SELECT attname, col_description(parent, attnum) AS description
             FROM pg_attribute WHERE attrelid = parent AND attnum > 0 AND NOT attisdropped LOOP
        EXECUTE format('COMMENT ON COLUMN %s.%I IS %L', part, r.attname, r.description);
    END LOOP;
    FOR r IN SELECT c.conname, obj_description(p.oid, 'pg_constraint') AS description
             FROM pg_constraint c JOIN pg_constraint p ON p.conrelid = parent
                AND (c.conparentid = p.oid OR (c.conparentid = 0 AND c.conname = p.conname))
             WHERE c.conrelid = part LOOP
        EXECUTE format('COMMENT ON CONSTRAINT %I ON %s IS %L', r.conname, part, r.description);
    END LOOP;
    FOR r IN SELECT i.indexrelid::regclass AS idx, obj_description(h.inhparent, 'pg_class') AS description
             FROM pg_index i JOIN pg_inherits h ON h.inhrelid = i.indexrelid
             WHERE i.indrelid = part LOOP
        EXECUTE format('COMMENT ON INDEX %s IS %L', r.idx, r.description);
    END LOOP;
END
$$;

-- Compare catalog bounds in a fixed time zone and date format. A matching name alone is insufficient.
CREATE FUNCTION iam.check_security_audit_partition(part regclass, start_date date)
RETURNS void LANGUAGE plpgsql
SET search_path = pg_catalog, pg_temp
SET TimeZone = 'UTC'
SET DateStyle = 'ISO, YMD'
SET lock_timeout = '5s'
AS $$
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM pg_inherits h JOIN pg_class c ON c.oid = h.inhrelid
        WHERE h.inhparent = 'iam.security_audit_log'::regclass AND h.inhrelid = part
          AND NOT h.inhdetachpending AND c.relnamespace = 'iam'::regnamespace
          AND c.relkind = 'r' AND c.relname = to_char(start_date, '"security_audit_log_y"YYYY"m"MM')
          AND pg_get_expr(c.relpartbound, c.oid) = format('FOR VALUES FROM (%L) TO (%L)',
                start_date::timestamptz, start_date::timestamptz + interval '1 month')
    ) THEN
        RAISE EXCEPTION 'Unexpected security audit partition';
    END IF;
END
$$;

CREATE FUNCTION iam.create_security_audit_partition(month date)
RETURNS boolean LANGUAGE plpgsql
SET search_path = pg_catalog, pg_temp
SET TimeZone = 'UTC'
SET DateStyle = 'ISO, YMD'
SET lock_timeout = '5s'
AS $$
DECLARE
    first_day date := date_trunc('month', month::timestamp)::date;
    child text := to_char(first_day, '"security_audit_log_y"YYYY"m"MM');
    part regclass := to_regclass(format('iam.%I', child));
BEGIN
    IF part IS NOT NULL THEN
        PERFORM iam.check_security_audit_partition(part, first_day);
        RETURN false;
    END IF;
    EXECUTE format('CREATE TABLE iam.%I PARTITION OF iam.security_audit_log FOR VALUES FROM (%L) TO (%L)',
                   child, first_day::timestamptz, first_day::timestamptz + interval '1 month');
    part := to_regclass(format('iam.%I', child));
    PERFORM iam.check_security_audit_partition(part, first_day);
    PERFORM iam.copy_security_audit_comments(part);
    RETURN true;
END
$$;

CREATE FUNCTION iam.ensure_security_audit_partitions()
RETURNS integer LANGUAGE plpgsql SECURITY DEFINER
SET search_path = pg_catalog, pg_temp
SET TimeZone = 'UTC'
SET DateStyle = 'ISO, YMD'
SET lock_timeout = '5s'
AS $$
DECLARE
    created integer := 0;
BEGIN
    PERFORM pg_advisory_xact_lock('iam.security_audit_log'::regclass::bigint);
    FOR i IN -1..3 LOOP
        IF iam.create_security_audit_partition((date_trunc('month', now()) + make_interval(months => i))::date) THEN
            created := created + 1;
        END IF;
    END LOOP;
    RETURN created;
END
$$;

CREATE FUNCTION iam.drop_security_audit_partitions_before(cutoff timestamptz)
RETURNS integer LANGUAGE plpgsql
SET search_path = pg_catalog, pg_temp
SET TimeZone = 'UTC'
SET DateStyle = 'ISO, YMD'
SET lock_timeout = '5s'
AS $$
DECLARE
    r record;
    first_day date;
    dropped integer := 0;
BEGIN
    FOR r IN SELECT c.oid, c.relname FROM pg_class c JOIN pg_inherits h ON h.inhrelid = c.oid
             WHERE h.inhparent = 'iam.security_audit_log'::regclass
               AND c.relname ~ '^security_audit_log_y[0-9]{4}m[0-9]{2}$' LOOP
        first_day := make_date(substring(r.relname from 'y([0-9]{4})m')::integer, right(r.relname, 2)::integer, 1);
        PERFORM iam.check_security_audit_partition(r.oid, first_day);
        IF first_day::timestamptz + interval '1 month' <= cutoff THEN
            EXECUTE format('LOCK TABLE iam.%I IN ACCESS EXCLUSIVE MODE', r.relname);
            PERFORM iam.check_security_audit_partition(to_regclass(format('iam.%I', r.relname)), first_day);
            EXECUTE format('DROP TABLE iam.%I', r.relname);
            dropped := dropped + 1;
        END IF;
    END LOOP;
    RETURN dropped;
END
$$;

CREATE FUNCTION iam.drop_expired_security_audit_partitions()
RETURNS integer LANGUAGE plpgsql SECURITY DEFINER
SET search_path = pg_catalog, pg_temp
SET TimeZone = 'UTC'
SET DateStyle = 'ISO, YMD'
SET lock_timeout = '5s'
AS $$
BEGIN
    PERFORM pg_advisory_xact_lock('iam.security_audit_log'::regclass::bigint);
    RETURN iam.drop_security_audit_partitions_before(now() - interval '1 year');
END
$$;

GRANT SELECT, INSERT ON iam.security_audit_log TO comms_app;    -- no UPDATE, DELETE, TRUNCATE (TRD 7.2)
REVOKE ALL ON FUNCTION iam.create_security_audit_partition(date),
                       iam.copy_security_audit_comments(regclass),
                       iam.check_security_audit_partition(regclass, date),
                       iam.ensure_security_audit_partitions(),
                       iam.drop_security_audit_partitions_before(timestamptz),
                       iam.drop_expired_security_audit_partitions() FROM PUBLIC;
GRANT EXECUTE ON FUNCTION iam.ensure_security_audit_partitions(),
                          iam.drop_expired_security_audit_partitions() TO comms_app;
SELECT iam.ensure_security_audit_partitions();
