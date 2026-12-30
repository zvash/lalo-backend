CREATE SCHEMA iam;
CREATE SCHEMA org;
CREATE SCHEMA chat;
CREATE SCHEMA search;
CREATE SCHEMA notify;
CREATE SCHEMA modulith;

-- The Backend role uses the schemas but owns nothing (TRD 7.4, 14.6).
-- Each table migration grants SELECT/INSERT/UPDATE/DELETE on its own tables to comms_app.
GRANT USAGE ON SCHEMA iam, org, chat, search, notify, modulith, platform TO comms_app;