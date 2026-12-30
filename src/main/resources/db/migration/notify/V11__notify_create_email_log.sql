-- TRD 7.2. One row per email operation key. No address, subject or body is stored (NFR-11).
CREATE TABLE notify.email_log
(
    id         UUID        CONSTRAINT email_log_id_nn         NOT NULL,
    org_id     UUID        CONSTRAINT email_log_org_id_nn     NOT NULL,                  -- Q13
    dedupe_key TEXT        CONSTRAINT email_log_dedupe_key_nn NOT NULL,
    template   TEXT        CONSTRAINT email_log_template_nn   NOT NULL,
    to_user_id UUID,                                                                      -- NULL for invitations
    status     TEXT        CONSTRAINT email_log_status_nn     NOT NULL,
    attempts   INTEGER     CONSTRAINT email_log_attempts_nn   NOT NULL DEFAULT 1,
    last_error TEXT,
    created_at TIMESTAMPTZ CONSTRAINT email_log_created_at_nn NOT NULL DEFAULT now(),
    sent_at    TIMESTAMPTZ,
    CONSTRAINT email_log_pkey PRIMARY KEY (id),
    CONSTRAINT email_log_dedupe_key_key UNIQUE (dedupe_key),
    CONSTRAINT email_log_dedupe_key_check CHECK (dedupe_key ~ '^[a-z]+:[0-9a-f-]{36}:[1-9][0-9]{0,8}$'),
    CONSTRAINT email_log_template_check CHECK (template IN ('INVITATION')),
    CONSTRAINT email_log_status_check CHECK (status IN ('SENDING', 'SENT', 'SKIPPED', 'FAILED')),
    CONSTRAINT email_log_attempts_check CHECK (attempts >= 1),
    -- Only an exception type, never a message (TRD 12.8).
    CONSTRAINT email_log_last_error_check CHECK (last_error ~ '^[A-Za-z][A-Za-z0-9_.$]{0,199}$'),
    CONSTRAINT email_log_sent_check CHECK ((status = 'SENT') = (sent_at IS NOT NULL))
);

GRANT SELECT, INSERT, UPDATE ON notify.email_log TO comms_app;   -- no DELETE until a purge exists (Q13)

COMMENT ON TABLE notify.email_log IS 'Delivery attempts and outcomes without message content.';
COMMENT ON COLUMN notify.email_log.id IS 'Delivery record ID.';
COMMENT ON COLUMN notify.email_log.org_id IS 'Organization requesting delivery.';
COMMENT ON COLUMN notify.email_log.dedupe_key IS 'Stable key for one requested send.';
COMMENT ON COLUMN notify.email_log.template IS 'Message template name.';
COMMENT ON COLUMN notify.email_log.to_user_id IS 'Recipient profile when known, absent for invitations.';
COMMENT ON COLUMN notify.email_log.status IS 'Delivery outcome or active claim.';
COMMENT ON COLUMN notify.email_log.attempts IS 'Number of recorded delivery attempts.';
COMMENT ON COLUMN notify.email_log.last_error IS 'Safe exception type from a failed attempt.';
COMMENT ON COLUMN notify.email_log.created_at IS 'Time the operation was first recorded.';
COMMENT ON COLUMN notify.email_log.sent_at IS 'Time the relay accepted the message.';
COMMENT ON CONSTRAINT email_log_id_nn ON notify.email_log IS 'Requires id on every row.';
COMMENT ON CONSTRAINT email_log_org_id_nn ON notify.email_log IS 'Requires org id on every row.';
COMMENT ON CONSTRAINT email_log_dedupe_key_nn ON notify.email_log IS 'Requires dedupe key on every row.';
COMMENT ON CONSTRAINT email_log_template_nn ON notify.email_log IS 'Requires template on every row.';
COMMENT ON CONSTRAINT email_log_status_nn ON notify.email_log IS 'Requires status on every row.';
COMMENT ON CONSTRAINT email_log_attempts_nn ON notify.email_log IS 'Requires attempts on every row.';
COMMENT ON CONSTRAINT email_log_created_at_nn ON notify.email_log IS 'Requires created at on every row.';
COMMENT ON CONSTRAINT email_log_pkey ON notify.email_log IS 'Identifies each delivery record.';
COMMENT ON INDEX notify.email_log_pkey IS 'Identifies each delivery record.';
COMMENT ON CONSTRAINT email_log_dedupe_key_key ON notify.email_log IS 'Prevents duplicate claims for one send.';
COMMENT ON INDEX notify.email_log_dedupe_key_key IS 'Prevents duplicate claims for one send.';
COMMENT ON CONSTRAINT email_log_dedupe_key_check ON notify.email_log IS 'Requires a lowercase operation, ID and positive send number.';
COMMENT ON CONSTRAINT email_log_template_check ON notify.email_log IS 'Allows only invitation mail.';
COMMENT ON CONSTRAINT email_log_status_check ON notify.email_log IS 'Limits delivery states.';
COMMENT ON CONSTRAINT email_log_attempts_check ON notify.email_log IS 'Counts at least one attempt.';
COMMENT ON CONSTRAINT email_log_last_error_check ON notify.email_log IS 'Restricts failure details to exception type characters.';
COMMENT ON CONSTRAINT email_log_sent_check ON notify.email_log IS 'Records relay acceptance time exactly for sent messages.';
