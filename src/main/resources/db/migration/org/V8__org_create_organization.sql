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
