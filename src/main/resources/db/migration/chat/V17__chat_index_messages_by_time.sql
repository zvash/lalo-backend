-- TRD 11.4. The search rebuild and the nightly reconciliation read USER messages of one workspace by creation time.
-- Creating it on the parent creates it on all 16 partitions.
CREATE INDEX message_workspace_created_idx ON chat.message (workspace_id, created_at, id) WHERE kind = 'USER';

COMMENT ON INDEX chat.message_workspace_created_idx IS
    'Reads user messages of one workspace by creation time for the search index.';

DO $$
DECLARE
    part regclass;
BEGIN
    FOR part IN SELECT inhrelid::regclass FROM pg_inherits WHERE inhparent = 'chat.message_workspace_created_idx'::regclass LOOP
        EXECUTE format('COMMENT ON INDEX %s IS %L', part,
                       obj_description('chat.message_workspace_created_idx'::regclass, 'pg_class'));
    END LOOP;
END
$$;
