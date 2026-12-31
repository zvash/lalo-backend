-- TRD 7.2 and 11.4. One row per search index: the published version and the progress of a rebuild.
CREATE TABLE search.index_state
(
    index_name      TEXT        CONSTRAINT index_state_index_name_nn      NOT NULL,
    alias           TEXT        CONSTRAINT index_state_alias_nn           NOT NULL,
    current_version INTEGER     CONSTRAINT index_state_current_version_nn NOT NULL DEFAULT 1,
    rebuild_status  TEXT        CONSTRAINT index_state_rebuild_status_nn  NOT NULL DEFAULT 'IDLE',
    rebuild_cursor  UUID,
    updated_at      TIMESTAMPTZ CONSTRAINT index_state_updated_at_nn      NOT NULL DEFAULT now(),
    CONSTRAINT index_state_pkey PRIMARY KEY (index_name),
    CONSTRAINT index_state_alias_key UNIQUE (alias),
    CONSTRAINT index_state_index_name_check CHECK (index_name IN ('members', 'messages')),
    CONSTRAINT index_state_current_version_check CHECK (current_version >= 1),
    CONSTRAINT index_state_rebuild_status_check CHECK (rebuild_status IN ('IDLE', 'RUNNING', 'FAILED')),
    CONSTRAINT index_state_rebuild_cursor_check CHECK (rebuild_cursor IS NULL OR rebuild_status <> 'IDLE')
);

-- Version 2 uses workspace routing and mappings (ADR-023).
INSERT INTO search.index_state (index_name, alias, current_version)
VALUES ('members', 'comms-members', 2), ('messages', 'comms-messages', 2);

-- Orders the writes of member documents, which have no version of their own.
CREATE SEQUENCE search.document_version AS BIGINT;

GRANT SELECT, UPDATE ON search.index_state TO comms_app;
GRANT USAGE ON SEQUENCE search.document_version TO comms_app;

COMMENT ON TABLE search.index_state IS 'Published version and rebuild progress of each search index.';
COMMENT ON COLUMN search.index_state.index_name IS 'Name of the index in the operations API: members or messages.';
COMMENT ON COLUMN search.index_state.alias IS 'OpenSearch alias that searches use.';
COMMENT ON COLUMN search.index_state.current_version IS 'Version behind the alias. The index name is the alias, -v and this number.';
COMMENT ON COLUMN search.index_state.rebuild_status IS 'IDLE, RUNNING (writes go to this version and the next one) or FAILED.';
COMMENT ON COLUMN search.index_state.rebuild_cursor IS 'Last workspace that the rebuild finished. Empty at the start and when idle.';
COMMENT ON COLUMN search.index_state.updated_at IS 'Time of the last change to this row.';
COMMENT ON CONSTRAINT index_state_index_name_nn ON search.index_state IS 'Every row names an index.';
COMMENT ON CONSTRAINT index_state_alias_nn ON search.index_state IS 'Every index has an alias.';
COMMENT ON CONSTRAINT index_state_current_version_nn ON search.index_state IS 'Every index has a published version.';
COMMENT ON CONSTRAINT index_state_rebuild_status_nn ON search.index_state IS 'Every index has a known rebuild state.';
COMMENT ON CONSTRAINT index_state_updated_at_nn ON search.index_state IS 'Every row records its last change.';
COMMENT ON CONSTRAINT index_state_pkey ON search.index_state IS 'Keeps one row per index.';
COMMENT ON CONSTRAINT index_state_alias_key ON search.index_state IS 'Prevents two indexes from sharing an alias.';
COMMENT ON CONSTRAINT index_state_index_name_check ON search.index_state IS 'Allows only the two known indexes.';
COMMENT ON CONSTRAINT index_state_current_version_check ON search.index_state IS 'Versions start at 1.';
COMMENT ON CONSTRAINT index_state_rebuild_status_check ON search.index_state IS 'Allows only IDLE, RUNNING and FAILED.';
COMMENT ON CONSTRAINT index_state_rebuild_cursor_check ON search.index_state IS 'An idle index has no rebuild progress.';
COMMENT ON INDEX search.index_state_pkey IS 'Finds the state of an index by name.';
COMMENT ON INDEX search.index_state_alias_key IS 'Enforces unique aliases.';
COMMENT ON SEQUENCE search.document_version IS
    'External version of member documents. Draw a value before reading the member. Rebuild both indexes after a restore to an earlier time.';
