CREATE TABLE iam.keycloak_event_cursor
(
    id UUID CONSTRAINT keycloak_event_cursor_id_nn NOT NULL DEFAULT uuidv7(),
    source TEXT CONSTRAINT keycloak_event_cursor_source_nn NOT NULL,
    scanned_through TIMESTAMPTZ CONSTRAINT keycloak_event_cursor_scanned_through_nn NOT NULL,
    updated_at TIMESTAMPTZ CONSTRAINT keycloak_event_cursor_updated_at_nn NOT NULL DEFAULT now(),
    CONSTRAINT keycloak_event_cursor_pkey PRIMARY KEY (id),
    CONSTRAINT keycloak_event_cursor_source_key UNIQUE (source),
    CONSTRAINT keycloak_event_cursor_source_check CHECK (source IN ('user-events', 'admin-events'))
);

GRANT SELECT, INSERT, UPDATE ON iam.keycloak_event_cursor TO comms_app;

COMMENT ON TABLE iam.keycloak_event_cursor IS 'Last complete scan of each Keycloak security event stream.';
COMMENT ON COLUMN iam.keycloak_event_cursor.id IS 'UUIDv7 of the checkpoint.';
COMMENT ON COLUMN iam.keycloak_event_cursor.source IS 'Keycloak event stream scanned by Identity.';
COMMENT ON COLUMN iam.keycloak_event_cursor.scanned_through IS 'Inclusive time through which all events were processed, even for an empty scan.';
COMMENT ON COLUMN iam.keycloak_event_cursor.updated_at IS 'Database transaction time when the checkpoint advanced.';
COMMENT ON CONSTRAINT keycloak_event_cursor_id_nn ON iam.keycloak_event_cursor IS 'Require a checkpoint ID.';
COMMENT ON CONSTRAINT keycloak_event_cursor_source_nn ON iam.keycloak_event_cursor IS 'Require a stream name.';
COMMENT ON CONSTRAINT keycloak_event_cursor_scanned_through_nn ON iam.keycloak_event_cursor IS 'Require a completed time boundary.';
COMMENT ON CONSTRAINT keycloak_event_cursor_updated_at_nn ON iam.keycloak_event_cursor IS 'Require a checkpoint update time.';
COMMENT ON CONSTRAINT keycloak_event_cursor_pkey ON iam.keycloak_event_cursor IS 'Identify each checkpoint.';
COMMENT ON CONSTRAINT keycloak_event_cursor_source_key ON iam.keycloak_event_cursor IS 'Keep one checkpoint per event stream.';
COMMENT ON CONSTRAINT keycloak_event_cursor_source_check ON iam.keycloak_event_cursor IS 'Allow only user and admin event streams.';
COMMENT ON INDEX iam.keycloak_event_cursor_pkey IS 'Enforce unique checkpoint IDs.';
COMMENT ON INDEX iam.keycloak_event_cursor_source_key IS 'Find and advance a checkpoint by stream name.';
