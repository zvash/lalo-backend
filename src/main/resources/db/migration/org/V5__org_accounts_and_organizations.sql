-- TRD 7.2. One profile per user (USR-01). Organizations creates it in the provisioning transaction.
CREATE TABLE org.user_profile
(
    user_id          UUID          CONSTRAINT user_profile_user_id_nn          NOT NULL,
    email            public.citext CONSTRAINT user_profile_email_nn            NOT NULL,
    email_version    BIGINT        CONSTRAINT user_profile_email_version_nn    NOT NULL DEFAULT 0,
    full_name        TEXT          CONSTRAINT user_profile_full_name_nn        NOT NULL,
    time_zone        TEXT          CONSTRAINT user_profile_time_zone_nn        NOT NULL,
    locale           TEXT          CONSTRAINT user_profile_locale_nn           NOT NULL,
    status           TEXT          CONSTRAINT user_profile_status_nn           NOT NULL DEFAULT 'ACTIVE',
    created_at       TIMESTAMPTZ   CONSTRAINT user_profile_created_at_nn       NOT NULL DEFAULT now(),
    updated_at       TIMESTAMPTZ   CONSTRAINT user_profile_updated_at_nn       NOT NULL DEFAULT now(),
    CONSTRAINT user_profile_pkey PRIMARY KEY (user_id),
    CONSTRAINT user_profile_email_key UNIQUE (email),
    CONSTRAINT user_profile_status_check CHECK (status IN ('ACTIVE', 'DISABLED', 'DELETED')),
    CONSTRAINT user_profile_full_name_check CHECK (char_length(full_name) BETWEEN 1 AND 100),
    CONSTRAINT user_profile_time_zone_check CHECK (char_length(time_zone) BETWEEN 1 AND 64),
    CONSTRAINT user_profile_locale_check CHECK (char_length(locale) BETWEEN 2 AND 35),
    CONSTRAINT user_profile_email_version_check CHECK (email_version >= 0)
);

GRANT SELECT, INSERT, UPDATE ON org.user_profile TO comms_app;

COMMENT ON TABLE org.user_profile IS 'Stores one profile per user across all organizations.';
COMMENT ON COLUMN org.user_profile.user_id IS 'User ID (UUIDv7) assigned by Identity.';
COMMENT ON COLUMN org.user_profile.email IS 'Verified email last applied to this profile.';
COMMENT ON COLUMN org.user_profile.email_version IS 'Latest email version applied from Identity.';
COMMENT ON COLUMN org.user_profile.full_name IS 'Full name of the user.';
COMMENT ON COLUMN org.user_profile.time_zone IS 'Preferred time zone for displaying dates and times.';
COMMENT ON COLUMN org.user_profile.locale IS 'Preferred language and regional settings.';
COMMENT ON COLUMN org.user_profile.status IS 'Current profile state, including soft deletion.';
COMMENT ON COLUMN org.user_profile.created_at IS 'Time when the profile was created.';
COMMENT ON COLUMN org.user_profile.updated_at IS 'Time when the profile was created or last changed.';

COMMENT ON CONSTRAINT user_profile_user_id_nn ON org.user_profile IS 'Every profile belongs to a user.';
COMMENT ON CONSTRAINT user_profile_email_nn ON org.user_profile IS 'Every profile has a verified email.';
COMMENT ON CONSTRAINT user_profile_email_version_nn ON org.user_profile IS 'Every profile tracks email changes.';
COMMENT ON CONSTRAINT user_profile_full_name_nn ON org.user_profile IS 'Every profile has a full name.';
COMMENT ON CONSTRAINT user_profile_time_zone_nn ON org.user_profile IS 'Every profile has a time zone.';
COMMENT ON CONSTRAINT user_profile_locale_nn ON org.user_profile IS 'Every profile has a locale.';
COMMENT ON CONSTRAINT user_profile_status_nn ON org.user_profile IS 'Every profile has a known state.';
COMMENT ON CONSTRAINT user_profile_created_at_nn ON org.user_profile IS 'Every profile records its creation time.';
COMMENT ON CONSTRAINT user_profile_updated_at_nn ON org.user_profile IS 'Every profile records its last change.';
COMMENT ON CONSTRAINT user_profile_pkey ON org.user_profile IS 'Prevents multiple profiles for one user.';
COMMENT ON CONSTRAINT user_profile_email_key ON org.user_profile IS
    'Prevents two profiles from sharing an email, even when the case differs.';
COMMENT ON CONSTRAINT user_profile_status_check ON org.user_profile IS 'Allows only ACTIVE, DISABLED and DELETED.';
COMMENT ON CONSTRAINT user_profile_full_name_check ON org.user_profile IS 'Limits full names to 1–100 code points.';
COMMENT ON CONSTRAINT user_profile_time_zone_check ON org.user_profile IS 'Limits time zone IDs to 1–64 characters.';
COMMENT ON CONSTRAINT user_profile_locale_check ON org.user_profile IS 'Limits locale tags to 2–35 characters.';
COMMENT ON CONSTRAINT user_profile_email_version_check ON org.user_profile IS 'Prevents negative email versions.';

COMMENT ON INDEX org.user_profile_pkey IS 'Finds a profile by user ID.';
COMMENT ON INDEX org.user_profile_email_key IS 'Finds a profile by email without regard to case.';

CREATE TABLE org.organization
(
    id          UUID          CONSTRAINT organization_id_nn         NOT NULL,
    slug        public.citext CONSTRAINT organization_slug_nn       NOT NULL,
    name        TEXT          CONSTRAINT organization_name_nn       NOT NULL,
    description TEXT,
    status      TEXT          CONSTRAINT organization_status_nn     NOT NULL DEFAULT 'ACTIVE',
    created_by  UUID          CONSTRAINT organization_created_by_nn NOT NULL,
    created_at  TIMESTAMPTZ   CONSTRAINT organization_created_at_nn NOT NULL DEFAULT now(),
    updated_at  TIMESTAMPTZ   CONSTRAINT organization_updated_at_nn NOT NULL DEFAULT now(),
    deleted_at  TIMESTAMPTZ,
    CONSTRAINT organization_pkey PRIMARY KEY (id),
    CONSTRAINT organization_slug_key UNIQUE (slug),
    CONSTRAINT organization_created_by_fkey FOREIGN KEY (created_by) REFERENCES org.user_profile (user_id),
    -- F3: citext regular expressions ignore case, so compare the text value.
    CONSTRAINT organization_slug_check
        CHECK (slug::text COLLATE "C" ~ '^[a-z0-9]+(-[a-z0-9]+)*$' AND char_length(slug::text) BETWEEN 3 AND 40),
    CONSTRAINT organization_name_check CHECK (char_length(name) BETWEEN 1 AND 100),
    CONSTRAINT organization_description_check CHECK (char_length(description) BETWEEN 1 AND 500),
    CONSTRAINT organization_status_check CHECK (status IN ('ACTIVE', 'SUSPENDED', 'DELETING')),
    CONSTRAINT organization_deleted_at_check CHECK ((status = 'DELETING') = (deleted_at IS NOT NULL))
);

GRANT SELECT, INSERT, UPDATE ON org.organization TO comms_app;   -- no DELETE until ORG-13 (milestone 20)

COMMENT ON TABLE org.organization IS 'Stores one row per organization.';
COMMENT ON COLUMN org.organization.id IS 'Organization ID used for tenant access.';
COMMENT ON COLUMN org.organization.slug IS 'Unique lower-case organization address.';
COMMENT ON COLUMN org.organization.name IS 'Name shown to members.';
COMMENT ON COLUMN org.organization.description IS 'Optional description shown to members.';
COMMENT ON COLUMN org.organization.status IS 'Current organization state.';
COMMENT ON COLUMN org.organization.created_by IS 'Profile that created this organization.';
COMMENT ON COLUMN org.organization.created_at IS 'Time of creation.';
COMMENT ON COLUMN org.organization.updated_at IS 'Time of the latest organization change.';
COMMENT ON COLUMN org.organization.deleted_at IS 'Time deletion was requested.';
COMMENT ON CONSTRAINT organization_id_nn ON org.organization IS 'Requires a value for id.';
COMMENT ON CONSTRAINT organization_slug_nn ON org.organization IS 'Requires a value for slug.';
COMMENT ON CONSTRAINT organization_name_nn ON org.organization IS 'Requires a value for name.';
COMMENT ON CONSTRAINT organization_status_nn ON org.organization IS 'Requires a value for status.';
COMMENT ON CONSTRAINT organization_created_by_nn ON org.organization IS 'Requires a value for created by.';
COMMENT ON CONSTRAINT organization_created_at_nn ON org.organization IS 'Requires a value for created at.';
COMMENT ON CONSTRAINT organization_updated_at_nn ON org.organization IS 'Requires a value for updated at.';
COMMENT ON CONSTRAINT organization_pkey ON org.organization IS 'One row per organization.';
COMMENT ON CONSTRAINT organization_slug_key ON org.organization IS 'Reserves each slug across all organizations.';
COMMENT ON CONSTRAINT organization_created_by_fkey ON org.organization IS 'Requires an existing creator profile.';
COMMENT ON CONSTRAINT organization_slug_check ON org.organization IS 'Requires 3 to 40 lower-case ASCII letters or digits with optional single hyphens between groups.';
COMMENT ON CONSTRAINT organization_name_check ON org.organization IS 'Limits names to 1 to 100 code points.';
COMMENT ON CONSTRAINT organization_description_check ON org.organization IS 'Limits nonempty descriptions to 500 code points.';
COMMENT ON CONSTRAINT organization_status_check ON org.organization IS 'Restricts organization states to active, suspended or deleting.';
COMMENT ON CONSTRAINT organization_deleted_at_check ON org.organization IS 'Requires a deletion time exactly while deleting.';
COMMENT ON INDEX org.organization_pkey IS 'Finds an organization by ID.';
COMMENT ON INDEX org.organization_slug_key IS 'Enforces case-insensitive slug uniqueness.';

CREATE TABLE org.organization_member
(
    org_id    UUID        CONSTRAINT organization_member_org_id_nn    NOT NULL,
    user_id   UUID        CONSTRAINT organization_member_user_id_nn   NOT NULL,
    role      TEXT        CONSTRAINT organization_member_role_nn      NOT NULL,
    status    TEXT        CONSTRAINT organization_member_status_nn    NOT NULL DEFAULT 'ACTIVE',
    joined_at TIMESTAMPTZ CONSTRAINT organization_member_joined_at_nn NOT NULL DEFAULT now(),
    ended_at  TIMESTAMPTZ,
    ended_by  UUID,
    CONSTRAINT organization_member_pkey PRIMARY KEY (org_id, user_id),
    CONSTRAINT organization_member_org_id_fkey FOREIGN KEY (org_id) REFERENCES org.organization (id),
    CONSTRAINT organization_member_user_id_fkey FOREIGN KEY (user_id) REFERENCES org.user_profile (user_id),
    CONSTRAINT organization_member_role_check CHECK (role IN ('OWNER', 'ADMIN', 'MEMBER')),
    CONSTRAINT organization_member_status_check CHECK (status IN ('ACTIVE', 'LEFT', 'REMOVED')),
    CONSTRAINT organization_member_ended_check CHECK (
        (status = 'ACTIVE' AND ended_at IS NULL AND ended_by IS NULL)
            OR (status <> 'ACTIVE' AND ended_at IS NOT NULL)),
    CONSTRAINT organization_member_left_check CHECK (status <> 'LEFT' OR (ended_by IS NOT NULL AND ended_by = user_id))
);

-- TRD 7.2 and 7.3: "my organizations" (USR-04). The primary key serves the per-request membership lookup,
-- the member list (prefix scan) and the owner and member counts under the organization lock.
CREATE INDEX organization_member_user_id_status_idx ON org.organization_member (user_id, status);

GRANT SELECT, INSERT, UPDATE ON org.organization_member TO comms_app;   -- no DELETE until ORG-13 and USR-06

COMMENT ON TABLE org.organization_member IS 'Stores one row per membership.';
COMMENT ON COLUMN org.organization_member.org_id IS 'Organization the user joined.';
COMMENT ON COLUMN org.organization_member.user_id IS 'Profile of the member.';
COMMENT ON COLUMN org.organization_member.role IS 'Organization role at present or at departure.';
COMMENT ON COLUMN org.organization_member.status IS 'Current membership state.';
COMMENT ON COLUMN org.organization_member.joined_at IS 'Time of the latest join.';
COMMENT ON COLUMN org.organization_member.ended_at IS 'Time the membership ended.';
COMMENT ON COLUMN org.organization_member.ended_by IS 'User who ended membership, if any.';
COMMENT ON CONSTRAINT organization_member_org_id_nn ON org.organization_member IS 'Requires a value for org id.';
COMMENT ON CONSTRAINT organization_member_user_id_nn ON org.organization_member IS 'Requires a value for user id.';
COMMENT ON CONSTRAINT organization_member_role_nn ON org.organization_member IS 'Requires a value for role.';
COMMENT ON CONSTRAINT organization_member_status_nn ON org.organization_member IS 'Requires a value for status.';
COMMENT ON CONSTRAINT organization_member_joined_at_nn ON org.organization_member IS 'Requires a value for joined at.';
COMMENT ON CONSTRAINT organization_member_pkey ON org.organization_member IS 'Keeps one membership per organization and user across rejoins.';
COMMENT ON CONSTRAINT organization_member_org_id_fkey ON org.organization_member IS 'Requires an existing organization.';
COMMENT ON CONSTRAINT organization_member_user_id_fkey ON org.organization_member IS 'Requires an existing profile.';
COMMENT ON CONSTRAINT organization_member_role_check ON org.organization_member IS 'Allows only Owner, Admin and Member roles.';
COMMENT ON CONSTRAINT organization_member_status_check ON org.organization_member IS 'Allows only active, left and removed states.';
COMMENT ON CONSTRAINT organization_member_ended_check ON org.organization_member IS 'Requires an end time for former members and no end data for active members.';
COMMENT ON CONSTRAINT organization_member_left_check ON org.organization_member IS 'Requires the departing user as actor for a voluntary departure.';
COMMENT ON INDEX org.organization_member_pkey IS 'Finds one membership or lists members by organization.';
COMMENT ON INDEX org.organization_member_user_id_status_idx IS 'Lists organizations by user and membership state.';
