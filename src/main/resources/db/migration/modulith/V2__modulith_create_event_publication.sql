-- Copy of the Spring Modulith 2.2.0 PostgreSQL schema (TRD 7.5, TR-12):
-- spring-modulith-events-jdbc-2.2.0.jar!/org/springframework/modulith/events/jdbc/schemas/v2/schema-postgresql.sql
-- Changes: schema "modulith", no IF NOT EXISTS (Flyway owns the table), grant for comms_app, and object comments.
-- At every Spring Modulith upgrade, compare with the new file. EventPublicationSchemaIT fails when the structure differs.
CREATE TABLE modulith.event_publication
(
  id                     UUID NOT NULL,
  listener_id            TEXT NOT NULL,
  event_type             TEXT NOT NULL,
  serialized_event       TEXT NOT NULL,
  publication_date       TIMESTAMP WITH TIME ZONE NOT NULL,
  completion_date        TIMESTAMP WITH TIME ZONE,
  status                 TEXT,
  completion_attempts    INT,
  last_resubmission_date TIMESTAMP WITH TIME ZONE,
  PRIMARY KEY (id)
);
CREATE INDEX event_publication_serialized_event_hash_idx ON modulith.event_publication USING hash(serialized_event);
CREATE INDEX event_publication_by_completion_date_idx ON modulith.event_publication (completion_date);

GRANT SELECT, INSERT, UPDATE, DELETE ON modulith.event_publication TO comms_app;

COMMENT ON TABLE modulith.event_publication IS
    'Tracks delivery of an event to one listener per row. Successful delivery removes the row.';

COMMENT ON COLUMN modulith.event_publication.id IS
    'Identifies this delivery across all attempts.';
COMMENT ON COLUMN modulith.event_publication.listener_id IS
    'Stable name of the listener that must receive the event.';
COMMENT ON COLUMN modulith.event_publication.event_type IS
    'Fully qualified Java class name used to load the event.';
COMMENT ON COLUMN modulith.event_publication.serialized_event IS
    'JSON payload used to recreate the event for another delivery attempt.';
COMMENT ON COLUMN modulith.event_publication.publication_date IS
    'Time of the original publication. Retry age is measured from this time.';
COMMENT ON COLUMN modulith.event_publication.completion_date IS
    'Time of successful completion in stores that retain completed rows. The application deletes them.';
COMMENT ON COLUMN modulith.event_publication.status IS
    'Current delivery state used to find failed or stalled work.';
COMMENT ON COLUMN modulith.event_publication.completion_attempts IS
    'Number of delivery attempts, including the first attempt.';
COMMENT ON COLUMN modulith.event_publication.last_resubmission_date IS
    'Time of the latest resubmission, initially set to the publication time.';

COMMENT ON CONSTRAINT event_publication_pkey ON modulith.event_publication IS
    'Ensures that each delivery has a unique ID.';
COMMENT ON CONSTRAINT event_publication_id_not_null ON modulith.event_publication IS
    'Requires an ID so the registry can track the delivery.';
COMMENT ON CONSTRAINT event_publication_listener_id_not_null ON modulith.event_publication IS
    'Requires a destination listener for every delivery.';
COMMENT ON CONSTRAINT event_publication_event_type_not_null ON modulith.event_publication IS
    'Requires the class name needed to read the stored payload.';
COMMENT ON CONSTRAINT event_publication_serialized_event_not_null ON modulith.event_publication IS
    'Requires the payload needed to retry delivery.';
COMMENT ON CONSTRAINT event_publication_publication_date_not_null ON modulith.event_publication IS
    'Requires a starting time for retry and staleness checks.';

COMMENT ON INDEX modulith.event_publication_pkey IS
    'Supports lookup and updates by delivery ID.';
COMMENT ON INDEX modulith.event_publication_serialized_event_hash_idx IS
    'Speeds up exact matches on the serialized event payload.';
COMMENT ON INDEX modulith.event_publication_by_completion_date_idx IS
    'Helps the registry find incomplete deliveries by checking for a null completion time.';
