-- TRD 7.2. One row per invitation (ORG-03, ORG-04). The application generates UUIDv7 IDs.
-- token_hash is SHA-256 of the 32 raw token bytes. The raw token exists only in the email (TRD 6.4).
CREATE TABLE org.invitation
(
    id           UUID          CONSTRAINT invitation_id_nn           NOT NULL,
    org_id       UUID          CONSTRAINT invitation_org_id_nn       NOT NULL,
    email        public.citext CONSTRAINT invitation_email_nn        NOT NULL,
    org_role         TEXT          CONSTRAINT invitation_org_role_nn         NOT NULL,
    token_hash   BYTEA,
    status       TEXT          CONSTRAINT invitation_status_nn       NOT NULL DEFAULT 'PENDING',
    send_number  INTEGER       CONSTRAINT invitation_send_number_nn  NOT NULL DEFAULT 1,          -- Q2
    invited_by   UUID          CONSTRAINT invitation_invited_by_nn   NOT NULL,
    created_at   TIMESTAMPTZ   CONSTRAINT invitation_created_at_nn   NOT NULL DEFAULT now(),
    last_sent_at TIMESTAMPTZ   CONSTRAINT invitation_last_sent_at_nn NOT NULL DEFAULT now(),      -- Q5, Q7
    expires_at   TIMESTAMPTZ   CONSTRAINT invitation_expires_at_nn   NOT NULL,
    accepted_at  TIMESTAMPTZ,
    accepted_by  UUID,
    ended_at     TIMESTAMPTZ,                                                                     -- Q5
    CONSTRAINT invitation_id_org_key UNIQUE (id, org_id),
    CONSTRAINT invitation_pkey PRIMARY KEY (id),
    CONSTRAINT invitation_token_hash_key UNIQUE (token_hash),
    CONSTRAINT invitation_org_id_fkey FOREIGN KEY (org_id) REFERENCES org.organization (id),
    CONSTRAINT invitation_invited_by_fkey FOREIGN KEY (invited_by) REFERENCES org.user_profile (user_id),
    CONSTRAINT invitation_accepted_by_fkey FOREIGN KEY (accepted_by) REFERENCES org.user_profile (user_id),
    -- Q6: the service stores lower-case ASCII addresses. The full syntax check stays in the application.
    CONSTRAINT invitation_email_check CHECK (
        email::text COLLATE "C" = lower(email::text) AND email::text ~ '^[\x21-\x7e]+@[\x21-\x7e]+$'
            AND char_length(email::text) <= 254),
    CONSTRAINT invitation_org_role_check CHECK (org_role IN ('ADMIN', 'MEMBER')),                             -- ORG-03
    CONSTRAINT invitation_status_check CHECK (status IN ('PENDING', 'ACCEPTED', 'REVOKED', 'EXPIRED')),
    CONSTRAINT invitation_token_hash_check CHECK (octet_length(token_hash) = 32),
    CONSTRAINT invitation_send_number_check CHECK (send_number BETWEEN 1 AND 5),
    CONSTRAINT invitation_expires_at_check CHECK (expires_at = last_sent_at + interval '168 hours'),
    CONSTRAINT invitation_accepted_check CHECK (
        (status = 'ACCEPTED') = (accepted_at IS NOT NULL) AND (accepted_at IS NULL) = (accepted_by IS NULL)),
    CONSTRAINT invitation_ended_check CHECK ((status IN ('REVOKED', 'EXPIRED')) = (ended_at IS NOT NULL))
);

-- TRD 7.2: one PENDING invitation per organization and address. EXPIRED rows do not block (F7).
CREATE UNIQUE INDEX invitation_pending_email_key ON org.invitation (org_id, email) WHERE status = 'PENDING';
-- List pages, newest first (Q12), and the daily count (Q7).
CREATE INDEX invitation_org_id_created_at_idx ON org.invitation (org_id, created_at DESC, id DESC);

GRANT SELECT, INSERT, UPDATE ON org.invitation TO comms_app;   -- no DELETE until the milestone 20 purge

COMMENT ON TABLE org.invitation IS 'Offers of organization membership.';
COMMENT ON COLUMN org.invitation.id IS 'Invitation ID.';
COMMENT ON COLUMN org.invitation.org_id IS 'Organization offering membership.';
COMMENT ON COLUMN org.invitation.email IS 'Normalized recipient address.';
COMMENT ON COLUMN org.invitation.org_role IS 'Role offered on joining.';
COMMENT ON COLUMN org.invitation.token_hash IS 'SHA-256 digest of the current secret, absent while waiting for delivery.';
COMMENT ON COLUMN org.invitation.status IS 'Stored state before accounting for elapsed time.';
COMMENT ON COLUMN org.invitation.send_number IS 'Number of requested sends including creation.';
COMMENT ON COLUMN org.invitation.invited_by IS 'Profile that created the invitation.';
COMMENT ON COLUMN org.invitation.created_at IS 'Creation time for the daily quota.';
COMMENT ON COLUMN org.invitation.last_sent_at IS 'Time of the latest send request.';
COMMENT ON COLUMN org.invitation.expires_at IS 'Deadline for accepting the current offer.';
COMMENT ON COLUMN org.invitation.accepted_at IS 'Time the recipient joined or confirmed membership.';
COMMENT ON COLUMN org.invitation.accepted_by IS 'Profile that accepted the offer.';
COMMENT ON COLUMN org.invitation.ended_at IS 'Time of revocation or recorded expiry.';
COMMENT ON CONSTRAINT invitation_id_nn ON org.invitation IS 'Requires id on every row.';
COMMENT ON CONSTRAINT invitation_org_id_nn ON org.invitation IS 'Requires org id on every row.';
COMMENT ON CONSTRAINT invitation_email_nn ON org.invitation IS 'Requires email on every row.';
COMMENT ON CONSTRAINT invitation_org_role_nn ON org.invitation IS 'Requires org_role on every row.';
COMMENT ON CONSTRAINT invitation_status_nn ON org.invitation IS 'Requires status on every row.';
COMMENT ON CONSTRAINT invitation_send_number_nn ON org.invitation IS 'Requires send number on every row.';
COMMENT ON CONSTRAINT invitation_invited_by_nn ON org.invitation IS 'Requires invited by on every row.';
COMMENT ON CONSTRAINT invitation_created_at_nn ON org.invitation IS 'Requires created at on every row.';
COMMENT ON CONSTRAINT invitation_last_sent_at_nn ON org.invitation IS 'Requires last sent at on every row.';
COMMENT ON CONSTRAINT invitation_expires_at_nn ON org.invitation IS 'Requires expires at on every row.';
COMMENT ON CONSTRAINT invitation_pkey ON org.invitation IS 'Identifies each invitation.';
COMMENT ON INDEX org.invitation_pkey IS 'Identifies each invitation.';
COMMENT ON CONSTRAINT invitation_token_hash_key ON org.invitation IS 'Prevents sharing a token across invitations.';
COMMENT ON INDEX org.invitation_token_hash_key IS 'Prevents sharing a token across invitations.';
COMMENT ON CONSTRAINT invitation_org_id_fkey ON org.invitation IS 'Requires an existing organization.';
COMMENT ON CONSTRAINT invitation_invited_by_fkey ON org.invitation IS 'Requires an existing inviter.';
COMMENT ON CONSTRAINT invitation_accepted_by_fkey ON org.invitation IS 'Requires an existing accepting profile.';
COMMENT ON CONSTRAINT invitation_email_check ON org.invitation IS 'Limits stored addresses to lowercase printable ASCII and 254 characters.';
COMMENT ON CONSTRAINT invitation_org_role_check ON org.invitation IS 'Allows only Admin and Member offers.';
COMMENT ON CONSTRAINT invitation_status_check ON org.invitation IS 'Limits invitation states.';
COMMENT ON CONSTRAINT invitation_token_hash_check ON org.invitation IS 'Requires a 32-byte digest when present.';
COMMENT ON CONSTRAINT invitation_send_number_check ON org.invitation IS 'Allows five sends including creation.';
COMMENT ON CONSTRAINT invitation_expires_at_check ON org.invitation IS 'Sets a seven-day lifetime after each request.';
COMMENT ON CONSTRAINT invitation_accepted_check ON org.invitation IS 'Requires both acceptance fields exactly on accepted offers.';
COMMENT ON CONSTRAINT invitation_ended_check ON org.invitation IS 'Records an end time only and always for revoked or expired offers.';
COMMENT ON INDEX org.invitation_pending_email_key IS 'Allows one pending offer per organization and address.';
COMMENT ON INDEX org.invitation_org_id_created_at_idx IS 'Supports newest-first pages and rolling daily counts.';

COMMENT ON CONSTRAINT invitation_id_org_key ON org.invitation IS 'Checks the organization of each workspace offer.';
COMMENT ON INDEX org.invitation_id_org_key IS 'Finds the invitation in its organization.';

CREATE TABLE org.invitation_workspace
(
    invitation_id   UUID CONSTRAINT invitation_workspace_invitation_id_nn NOT NULL,
    workspace_id    UUID CONSTRAINT invitation_workspace_workspace_id_nn NOT NULL,
    org_id          UUID CONSTRAINT invitation_workspace_org_id_nn NOT NULL,
    role            TEXT CONSTRAINT invitation_workspace_role_nn NOT NULL,
    CONSTRAINT invitation_workspace_pkey PRIMARY KEY (invitation_id, workspace_id),
    CONSTRAINT invitation_workspace_invitation_fkey FOREIGN KEY (invitation_id, org_id) REFERENCES org.invitation (id, org_id),
    CONSTRAINT invitation_workspace_workspace_fkey FOREIGN KEY (workspace_id, org_id) REFERENCES org.workspace (id, org_id),
    CONSTRAINT invitation_workspace_role_check CHECK (role IN ('ADMIN','MEMBER'))
);

GRANT SELECT, INSERT, UPDATE ON org.invitation_workspace TO comms_app;

COMMENT ON TABLE org.invitation_workspace IS 'Workspace roles offered in an invitation.';
COMMENT ON COLUMN org.invitation_workspace.invitation_id IS 'Invitation containing this offer.';
COMMENT ON CONSTRAINT invitation_workspace_invitation_id_nn ON org.invitation_workspace IS 'Requires invitation id.';
COMMENT ON COLUMN org.invitation_workspace.workspace_id IS 'Workspace that owns this row.';
COMMENT ON CONSTRAINT invitation_workspace_workspace_id_nn ON org.invitation_workspace IS 'Requires workspace id.';
COMMENT ON COLUMN org.invitation_workspace.org_id IS 'Parent organization of both records.';
COMMENT ON CONSTRAINT invitation_workspace_org_id_nn ON org.invitation_workspace IS 'Requires org id.';
COMMENT ON COLUMN org.invitation_workspace.role IS 'Role in this workspace.';
COMMENT ON CONSTRAINT invitation_workspace_role_nn ON org.invitation_workspace IS 'Requires role.';
COMMENT ON CONSTRAINT invitation_workspace_pkey ON org.invitation_workspace IS 'One offer per workspace and invitation.';
COMMENT ON INDEX org.invitation_workspace_pkey IS 'One offer per workspace and invitation.';
COMMENT ON CONSTRAINT invitation_workspace_invitation_fkey ON org.invitation_workspace IS 'Requires the organization of the invitation.';
COMMENT ON CONSTRAINT invitation_workspace_workspace_fkey ON org.invitation_workspace IS 'Requires a workspace in this organization.';
COMMENT ON CONSTRAINT invitation_workspace_role_check ON org.invitation_workspace IS 'Allows only workspace roles.';
