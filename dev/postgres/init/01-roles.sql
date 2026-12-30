CREATE ROLE comms_owner LOGIN PASSWORD 'local-owner';   -- owns the schemas; used by Flyway
CREATE ROLE comms_app   LOGIN PASSWORD 'local-app';     -- used by the Backend; no BYPASSRLS
GRANT CONNECT, CREATE ON DATABASE comms TO comms_owner;
GRANT CONNECT ON DATABASE comms TO comms_app;
CREATE EXTENSION IF NOT EXISTS citext;