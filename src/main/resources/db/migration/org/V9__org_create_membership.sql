CREATE TABLE org.membership
(
    org_id    UUID        CONSTRAINT membership_org_id_nn    NOT NULL,
    user_id   UUID        CONSTRAINT membership_user_id_nn   NOT NULL,
    role      TEXT        CONSTRAINT membership_role_nn      NOT NULL,
    status    TEXT        CONSTRAINT membership_status_nn    NOT NULL DEFAULT 'ACTIVE',
    joined_at TIMESTAMPTZ CONSTRAINT membership_joined_at_nn NOT NULL DEFAULT now(),
    ended_at  TIMESTAMPTZ,
    ended_by  UUID,
    CONSTRAINT membership_pkey PRIMARY KEY (org_id, user_id),
    CONSTRAINT membership_org_id_fkey FOREIGN KEY (org_id) REFERENCES org.organization (id),
    CONSTRAINT membership_user_id_fkey FOREIGN KEY (user_id) REFERENCES org.user_profile (user_id),
    CONSTRAINT membership_role_check CHECK (role IN ('OWNER', 'ADMIN', 'MEMBER')),
    CONSTRAINT membership_status_check CHECK (status IN ('ACTIVE', 'LEFT', 'REMOVED')),
    CONSTRAINT membership_ended_check CHECK (
        (status = 'ACTIVE' AND ended_at IS NULL AND ended_by IS NULL)
            OR (status <> 'ACTIVE' AND ended_at IS NOT NULL)),
    CONSTRAINT membership_left_check CHECK (status <> 'LEFT' OR (ended_by IS NOT NULL AND ended_by = user_id))
);

-- TRD 7.2 and 7.3: "my organizations" (USR-04). The primary key serves the per-request membership lookup,
-- the member list (prefix scan) and the owner and member counts under the organization lock.
CREATE INDEX membership_user_id_status_idx ON org.membership (user_id, status);

GRANT SELECT, INSERT, UPDATE ON org.membership TO comms_app;   -- no DELETE until ORG-13 and USR-06

COMMENT ON TABLE org.membership IS 'Stores one row per membership.';
COMMENT ON COLUMN org.membership.org_id IS 'Organization the user joined.';
COMMENT ON COLUMN org.membership.user_id IS 'Profile of the member.';
COMMENT ON COLUMN org.membership.role IS 'Organization role at present or at departure.';
COMMENT ON COLUMN org.membership.status IS 'Current membership state.';
COMMENT ON COLUMN org.membership.joined_at IS 'Time of the latest join.';
COMMENT ON COLUMN org.membership.ended_at IS 'Time the membership ended.';
COMMENT ON COLUMN org.membership.ended_by IS 'User who ended membership, if any.';
COMMENT ON CONSTRAINT membership_org_id_nn ON org.membership IS 'Requires a value for org id.';
COMMENT ON CONSTRAINT membership_user_id_nn ON org.membership IS 'Requires a value for user id.';
COMMENT ON CONSTRAINT membership_role_nn ON org.membership IS 'Requires a value for role.';
COMMENT ON CONSTRAINT membership_status_nn ON org.membership IS 'Requires a value for status.';
COMMENT ON CONSTRAINT membership_joined_at_nn ON org.membership IS 'Requires a value for joined at.';
COMMENT ON CONSTRAINT membership_pkey ON org.membership IS 'Keeps one membership per organization and user across rejoins.';
COMMENT ON CONSTRAINT membership_org_id_fkey ON org.membership IS 'Requires an existing organization.';
COMMENT ON CONSTRAINT membership_user_id_fkey ON org.membership IS 'Requires an existing profile.';
COMMENT ON CONSTRAINT membership_role_check ON org.membership IS 'Allows only Owner, Admin and Member roles.';
COMMENT ON CONSTRAINT membership_status_check ON org.membership IS 'Allows only active, left and removed states.';
COMMENT ON CONSTRAINT membership_ended_check ON org.membership IS 'Requires an end time for former members and no end data for active members.';
COMMENT ON CONSTRAINT membership_left_check ON org.membership IS 'Requires the departing user as actor for a voluntary departure.';
COMMENT ON INDEX org.membership_pkey IS 'Finds one membership or lists members by organization.';
COMMENT ON INDEX org.membership_user_id_status_idx IS 'Lists organizations by user and membership state.';
