-- TRD 7.2 and 8.1. One row per Keycloak account. The first authenticated request creates it.
CREATE TABLE iam.identity_link
(
    user_id          UUID          CONSTRAINT identity_link_user_id_nn         NOT NULL,
    issuer           TEXT          CONSTRAINT identity_link_issuer_nn          NOT NULL,
    subject          TEXT          CONSTRAINT identity_link_subject_nn         NOT NULL,
    email            public.citext CONSTRAINT identity_link_email_nn           NOT NULL,
    email_token_iat  TIMESTAMPTZ   CONSTRAINT identity_link_email_token_iat_nn NOT NULL,
    email_version    BIGINT        CONSTRAINT identity_link_email_version_nn   NOT NULL DEFAULT 0,
    status           TEXT          CONSTRAINT identity_link_status_nn          NOT NULL DEFAULT 'ACTIVE',
    created_at       TIMESTAMPTZ   CONSTRAINT identity_link_created_at_nn      NOT NULL DEFAULT now(),
    last_seen_at     TIMESTAMPTZ   CONSTRAINT identity_link_last_seen_at_nn    NOT NULL DEFAULT now(),
    CONSTRAINT identity_link_pkey PRIMARY KEY (user_id),
    CONSTRAINT identity_link_issuer_subject_key UNIQUE (issuer, subject),
    CONSTRAINT identity_link_status_check CHECK (status IN ('ACTIVE', 'DISABLED')),
    CONSTRAINT identity_link_email_version_check CHECK (email_version >= 0)
);

GRANT SELECT, INSERT, UPDATE ON iam.identity_link TO lalo_app;

COMMENT ON TABLE iam.identity_link IS
    'Links one Keycloak account to one Lalo user ID. Created on the first request of the account.';
COMMENT ON COLUMN iam.identity_link.user_id IS 'Lalo user ID (UUIDv7) used by all modules.';
COMMENT ON COLUMN iam.identity_link.issuer IS 'Token issuer (iss) of the realm that owns the account.';
COMMENT ON COLUMN iam.identity_link.subject IS 'Keycloak account ID (sub) inside the issuer.';
COMMENT ON COLUMN iam.identity_link.email IS 'Last verified email seen in a token. Compared without case.';
COMMENT ON COLUMN iam.identity_link.email_token_iat IS 'Latest token issue time accepted for the verified email.';
COMMENT ON COLUMN iam.identity_link.email_version IS 'Counts email changes. Listeners apply only newer versions.';
COMMENT ON COLUMN iam.identity_link.status IS 'ACTIVE or DISABLED. Disabled accounts cannot use the API.';
COMMENT ON COLUMN iam.identity_link.created_at IS 'Time of the first request of the account.';
COMMENT ON COLUMN iam.identity_link.last_seen_at IS 'Time of a recent request, updated at most once an hour.';

COMMENT ON CONSTRAINT identity_link_user_id_nn ON iam.identity_link IS 'Every link needs a Lalo user ID.';
COMMENT ON CONSTRAINT identity_link_issuer_nn ON iam.identity_link IS 'Every link needs the issuer of its tokens.';
COMMENT ON CONSTRAINT identity_link_subject_nn ON iam.identity_link IS 'Every link needs the Keycloak account ID.';
COMMENT ON CONSTRAINT identity_link_email_nn ON iam.identity_link IS 'Every account has a verified email.';
COMMENT ON CONSTRAINT identity_link_email_token_iat_nn ON iam.identity_link IS 'Every link records the token issue time.';
COMMENT ON CONSTRAINT identity_link_email_version_nn ON iam.identity_link IS 'Every link has an email version.';
COMMENT ON CONSTRAINT identity_link_status_nn ON iam.identity_link IS 'Every link has a status.';
COMMENT ON CONSTRAINT identity_link_created_at_nn ON iam.identity_link IS 'Every link records when it was created.';
COMMENT ON CONSTRAINT identity_link_last_seen_at_nn ON iam.identity_link IS 'Every link records a recent use.';
COMMENT ON CONSTRAINT identity_link_pkey ON iam.identity_link IS 'One link per Lalo user ID.';
COMMENT ON CONSTRAINT identity_link_issuer_subject_key ON iam.identity_link IS
    'One Lalo user per account. Stops a second insert when two first requests run at the same time.';
COMMENT ON CONSTRAINT identity_link_status_check ON iam.identity_link IS 'Allows only the known statuses.';
COMMENT ON CONSTRAINT identity_link_email_version_check ON iam.identity_link IS 'Prevents negative email versions.';

COMMENT ON INDEX iam.identity_link_pkey IS 'Finds a link by Lalo user ID.';
COMMENT ON INDEX iam.identity_link_issuer_subject_key IS 'Finds the account by token issuer and subject.';
