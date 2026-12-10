CREATE ROLE lalo_owner LOGIN PASSWORD 'local-owner';   -- owns the schemas; used by Flyway
CREATE ROLE lalo_app   LOGIN PASSWORD 'local-app';     -- used by the Backend; no BYPASSRLS
GRANT CONNECT, CREATE ON DATABASE lalo TO lalo_owner;
GRANT CONNECT ON DATABASE lalo TO lalo_app;
CREATE EXTENSION IF NOT EXISTS citext;