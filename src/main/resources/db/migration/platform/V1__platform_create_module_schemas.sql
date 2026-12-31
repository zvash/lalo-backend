CREATE SCHEMA iam;
CREATE SCHEMA org;
CREATE SCHEMA chat;
CREATE SCHEMA search;
CREATE SCHEMA notify;
CREATE SCHEMA modulith;

-- The Backend role uses the schemas but owns nothing (TRD 7.4, 14.6).
-- Each table migration grants SELECT/INSERT/UPDATE/DELETE on its own tables to comms_app.
GRANT USAGE ON SCHEMA iam, org, chat, search, notify, modulith, platform TO comms_app;

-- ShedLock's usingDbTime() stores and compares UTC values without a time zone (TRD 7.1).
CREATE TABLE platform.shedlock
(
    name       VARCHAR(64)                 CONSTRAINT shedlock_name_nn NOT NULL,
    lock_until TIMESTAMP WITHOUT TIME ZONE CONSTRAINT shedlock_lock_until_nn NOT NULL,
    locked_at  TIMESTAMP WITHOUT TIME ZONE CONSTRAINT shedlock_locked_at_nn NOT NULL,
    locked_by  VARCHAR(255)                CONSTRAINT shedlock_locked_by_nn NOT NULL,
    CONSTRAINT shedlock_pkey PRIMARY KEY (name)
);

GRANT SELECT, INSERT, UPDATE ON platform.shedlock TO comms_app;

COMMENT ON TABLE platform.shedlock IS
    'Stores one lease per lock name so instances can coordinate scheduled jobs.';
COMMENT ON COLUMN platform.shedlock.name IS
    'Lock name shared by all instances of the job.';
COMMENT ON COLUMN platform.shedlock.lock_until IS
    'UTC time when another instance may acquire the lock.';
COMMENT ON COLUMN platform.shedlock.locked_at IS
    'UTC time when an instance last acquired the lock.';
COMMENT ON COLUMN platform.shedlock.locked_by IS
    'Host name of the instance that last acquired the lock.';

COMMENT ON CONSTRAINT shedlock_name_nn ON platform.shedlock IS
    'Every lease must identify the lock it covers.';
COMMENT ON CONSTRAINT shedlock_lock_until_nn ON platform.shedlock IS
    'Every lease must expire so another instance can take over after a crash.';
COMMENT ON CONSTRAINT shedlock_locked_at_nn ON platform.shedlock IS
    'Every lease must record when it started.';
COMMENT ON CONSTRAINT shedlock_locked_by_nn ON platform.shedlock IS
    'Every lease must identify the host that acquired it.';
COMMENT ON CONSTRAINT shedlock_pkey ON platform.shedlock IS
    'Prevents competing instances from creating separate leases for the same lock.';
COMMENT ON INDEX platform.shedlock_pkey IS
    'Finds the unique lease by lock name when acquiring or releasing a lock.';
