CREATE TABLE org.workspace
(
    id              UUID CONSTRAINT workspace_id_nn NOT NULL,
    org_id          UUID CONSTRAINT workspace_org_id_nn NOT NULL,
    slug            public.citext CONSTRAINT workspace_slug_nn NOT NULL,
    name            public.citext CONSTRAINT workspace_name_nn NOT NULL,
    description     TEXT,
    status          TEXT CONSTRAINT workspace_status_nn NOT NULL DEFAULT 'ACTIVE',
    created_by      UUID CONSTRAINT workspace_created_by_nn NOT NULL,
    created_at      TIMESTAMPTZ CONSTRAINT workspace_created_at_nn NOT NULL DEFAULT now(),
    updated_at      TIMESTAMPTZ CONSTRAINT workspace_updated_at_nn NOT NULL DEFAULT now(),
    CONSTRAINT workspace_pkey PRIMARY KEY (id),
    CONSTRAINT workspace_org_fkey FOREIGN KEY (org_id) REFERENCES org.organization (id),
    CONSTRAINT workspace_creator_fkey FOREIGN KEY (created_by) REFERENCES org.user_profile (user_id),
    CONSTRAINT workspace_id_org_key UNIQUE (id, org_id),
    CONSTRAINT workspace_slug_key UNIQUE (org_id, slug),
    CONSTRAINT workspace_name_key UNIQUE (org_id, name),
    CONSTRAINT workspace_slug_check CHECK (slug::text COLLATE "C" ~ '^[a-z0-9]+(-[a-z0-9]+)*$' AND char_length(slug::text) BETWEEN 3 AND 40),
    CONSTRAINT workspace_name_check CHECK (char_length(name) BETWEEN 1 AND 100),
    CONSTRAINT workspace_description_check CHECK (char_length(description) BETWEEN 1 AND 500),
    CONSTRAINT workspace_status_check CHECK (status IN ('ACTIVE','DELETING'))
);

GRANT SELECT, INSERT, UPDATE ON org.workspace TO comms_app;

COMMENT ON TABLE org.workspace IS 'One tenant within an organization.';
COMMENT ON COLUMN org.workspace.id IS 'Permanent workspace ID.';
COMMENT ON CONSTRAINT workspace_id_nn ON org.workspace IS 'Requires id.';
COMMENT ON COLUMN org.workspace.org_id IS 'Parent organization.';
COMMENT ON CONSTRAINT workspace_org_id_nn ON org.workspace IS 'Requires org id.';
COMMENT ON COLUMN org.workspace.slug IS 'Permanent address within the organization.';
COMMENT ON CONSTRAINT workspace_slug_nn ON org.workspace IS 'Requires slug.';
COMMENT ON COLUMN org.workspace.name IS 'Name shown to members.';
COMMENT ON CONSTRAINT workspace_name_nn ON org.workspace IS 'Requires name.';
COMMENT ON COLUMN org.workspace.description IS 'Optional description.';
COMMENT ON COLUMN org.workspace.status IS 'Current workspace state.';
COMMENT ON CONSTRAINT workspace_status_nn ON org.workspace IS 'Requires status.';
COMMENT ON COLUMN org.workspace.created_by IS 'Profile that created this row.';
COMMENT ON CONSTRAINT workspace_created_by_nn ON org.workspace IS 'Requires created by.';
COMMENT ON COLUMN org.workspace.created_at IS 'Time of creation.';
COMMENT ON CONSTRAINT workspace_created_at_nn ON org.workspace IS 'Requires created at.';
COMMENT ON COLUMN org.workspace.updated_at IS 'Time of the latest change.';
COMMENT ON CONSTRAINT workspace_updated_at_nn ON org.workspace IS 'Requires updated at.';
COMMENT ON CONSTRAINT workspace_pkey ON org.workspace IS 'Identifies one workspace.';
COMMENT ON INDEX org.workspace_pkey IS 'Identifies one workspace.';
COMMENT ON CONSTRAINT workspace_org_fkey ON org.workspace IS 'Requires the parent organization.';
COMMENT ON CONSTRAINT workspace_creator_fkey ON org.workspace IS 'Requires the creator profile.';
COMMENT ON CONSTRAINT workspace_id_org_key ON org.workspace IS 'Checks the parent of dependent rows.';
COMMENT ON INDEX org.workspace_id_org_key IS 'Checks the parent of dependent rows.';
COMMENT ON CONSTRAINT workspace_slug_key ON org.workspace IS 'Reserves each slug in its organization.';
COMMENT ON INDEX org.workspace_slug_key IS 'Reserves each slug in its organization.';
COMMENT ON CONSTRAINT workspace_name_key ON org.workspace IS 'Reserves each name in its organization regardless of case.';
COMMENT ON INDEX org.workspace_name_key IS 'Reserves each name in its organization regardless of case.';
COMMENT ON CONSTRAINT workspace_slug_check ON org.workspace IS 'Requires a lower-case slug of 3 to 40 characters.';
COMMENT ON CONSTRAINT workspace_name_check ON org.workspace IS 'Limits names to 1 to 100 characters.';
COMMENT ON CONSTRAINT workspace_description_check ON org.workspace IS 'Limits nonempty descriptions to 500 characters.';
COMMENT ON CONSTRAINT workspace_status_check ON org.workspace IS 'Allows only active or deleting workspaces.';

CREATE TABLE org.workspace_handle
(
    workspace_id    UUID CONSTRAINT workspace_handle_workspace_id_nn NOT NULL,
    handle          public.citext CONSTRAINT workspace_handle_handle_nn NOT NULL,
    kind            TEXT CONSTRAINT workspace_handle_kind_nn NOT NULL,
    target_id       UUID CONSTRAINT workspace_handle_target_id_nn NOT NULL,
    user_target     UUID GENERATED ALWAYS AS (CASE WHEN kind = 'USER' THEN target_id END) STORED,
    group_target    UUID GENERATED ALWAYS AS (CASE WHEN kind = 'USER_GROUP' THEN target_id END) STORED,
    created_at      TIMESTAMPTZ CONSTRAINT workspace_handle_created_at_nn NOT NULL DEFAULT now(),
    CONSTRAINT workspace_handle_pkey PRIMARY KEY (workspace_id, handle),
    CONSTRAINT workspace_handle_workspace_fkey FOREIGN KEY (workspace_id) REFERENCES org.workspace (id),
    CONSTRAINT workspace_handle_kind_check CHECK (kind IN ('USER','USER_GROUP')),
    CONSTRAINT workspace_handle_handle_check CHECK (handle::text COLLATE "C" ~ '^[a-z][a-z0-9]*([._-][a-z0-9]+)*$' AND char_length(handle::text) BETWEEN 3 AND 30),
    CONSTRAINT workspace_handle_user_key UNIQUE (workspace_id, handle, user_target),
    CONSTRAINT workspace_handle_group_key UNIQUE (workspace_id, handle, group_target)
);

GRANT SELECT, INSERT, UPDATE, DELETE ON org.workspace_handle TO comms_app;

COMMENT ON TABLE org.workspace_handle IS 'Shared reservations for usernames and user group handles.';
COMMENT ON COLUMN org.workspace_handle.workspace_id IS 'Workspace that owns this row.';
COMMENT ON CONSTRAINT workspace_handle_workspace_id_nn ON org.workspace_handle IS 'Requires workspace id.';
COMMENT ON COLUMN org.workspace_handle.handle IS 'Lower-case handle without the mention prefix.';
COMMENT ON CONSTRAINT workspace_handle_handle_nn ON org.workspace_handle IS 'Requires handle.';
COMMENT ON COLUMN org.workspace_handle.kind IS 'Type of the target.';
COMMENT ON CONSTRAINT workspace_handle_kind_nn ON org.workspace_handle IS 'Requires kind.';
COMMENT ON COLUMN org.workspace_handle.target_id IS 'User or group that owns the handle.';
COMMENT ON CONSTRAINT workspace_handle_target_id_nn ON org.workspace_handle IS 'Requires target id.';
COMMENT ON COLUMN org.workspace_handle.user_target IS 'Foreign key target for user reservations only.';
COMMENT ON COLUMN org.workspace_handle.group_target IS 'Foreign key target for group reservations only.';
COMMENT ON COLUMN org.workspace_handle.created_at IS 'Time the handle was reserved.';
COMMENT ON CONSTRAINT workspace_handle_created_at_nn ON org.workspace_handle IS 'Requires created at.';
COMMENT ON CONSTRAINT workspace_handle_pkey ON org.workspace_handle IS 'Reserves a handle once across both kinds.';
COMMENT ON INDEX org.workspace_handle_pkey IS 'Reserves a handle once across both kinds.';
COMMENT ON CONSTRAINT workspace_handle_workspace_fkey ON org.workspace_handle IS 'Requires a workspace.';
COMMENT ON CONSTRAINT workspace_handle_kind_check ON org.workspace_handle IS 'Restricts the target types.';
COMMENT ON CONSTRAINT workspace_handle_handle_check ON org.workspace_handle IS 'Requires a lower-case handle of 3 to 30 characters.';
COMMENT ON CONSTRAINT workspace_handle_user_key ON org.workspace_handle IS 'Allows members to reference their own reservation.';
COMMENT ON INDEX org.workspace_handle_user_key IS 'Allows members to reference their own reservation.';
COMMENT ON CONSTRAINT workspace_handle_group_key ON org.workspace_handle IS 'Allows groups to reference their own reservation.';
COMMENT ON INDEX org.workspace_handle_group_key IS 'Allows groups to reference their own reservation.';

CREATE TABLE org.workspace_member
(
    workspace_id    UUID CONSTRAINT workspace_member_workspace_id_nn NOT NULL,
    user_id         UUID CONSTRAINT workspace_member_user_id_nn NOT NULL,
    org_id          UUID CONSTRAINT workspace_member_org_id_nn NOT NULL,
    role            TEXT CONSTRAINT workspace_member_role_nn NOT NULL,
    status          TEXT CONSTRAINT workspace_member_status_nn NOT NULL DEFAULT 'ACTIVE',
    username        public.citext CONSTRAINT workspace_member_username_nn NOT NULL,
    full_name       TEXT CONSTRAINT workspace_member_full_name_nn NOT NULL,
    display_name    TEXT,
    joined_at       TIMESTAMPTZ CONSTRAINT workspace_member_joined_at_nn NOT NULL DEFAULT clock_timestamp(),
    ended_at        TIMESTAMPTZ,
    ended_by        UUID,
    CONSTRAINT workspace_member_pkey PRIMARY KEY (workspace_id, user_id),
    CONSTRAINT workspace_member_workspace_fkey FOREIGN KEY (workspace_id, org_id) REFERENCES org.workspace (id, org_id),
    CONSTRAINT workspace_member_organization_member_fkey FOREIGN KEY (org_id, user_id) REFERENCES org.organization_member,
    CONSTRAINT workspace_member_username_key UNIQUE (workspace_id, username),
    CONSTRAINT workspace_member_target_key UNIQUE (workspace_id, username, user_id),
    CONSTRAINT workspace_member_handle_fkey FOREIGN KEY (workspace_id, username, user_id) REFERENCES org.workspace_handle (workspace_id, handle, user_target) DEFERRABLE INITIALLY DEFERRED,
    CONSTRAINT workspace_member_username_check CHECK (username::text COLLATE "C" ~ '^[a-z][a-z0-9]*([._-][a-z0-9]+)*$' AND char_length(username::text) BETWEEN 3 AND 30),
    CONSTRAINT workspace_member_full_name_check CHECK (char_length(full_name) BETWEEN 1 AND 100),
    CONSTRAINT workspace_member_display_name_check CHECK (char_length(display_name) BETWEEN 2 AND 100),
    CONSTRAINT workspace_member_role_check CHECK (role IN ('ADMIN','MEMBER')),
    CONSTRAINT workspace_member_status_check CHECK (status IN ('ACTIVE','LEFT','REMOVED')),
    CONSTRAINT workspace_member_ended_check CHECK ((status = 'ACTIVE' AND ended_at IS NULL AND ended_by IS NULL) OR (status <> 'ACTIVE' AND ended_at IS NOT NULL)),
    CONSTRAINT workspace_member_left_check CHECK (status <> 'LEFT' OR (ended_by IS NOT NULL AND ended_by = user_id))
);
CREATE INDEX workspace_member_user_status_idx ON org.workspace_member (user_id, status);
CREATE INDEX workspace_member_org_user_idx ON org.workspace_member (org_id, user_id);

GRANT SELECT, INSERT, UPDATE ON org.workspace_member TO comms_app;

COMMENT ON TABLE org.workspace_member IS 'Current and former members of a workspace.';
COMMENT ON COLUMN org.workspace_member.workspace_id IS 'Workspace that owns this row.';
COMMENT ON CONSTRAINT workspace_member_workspace_id_nn ON org.workspace_member IS 'Requires workspace id.';
COMMENT ON COLUMN org.workspace_member.user_id IS 'Member profile.';
COMMENT ON CONSTRAINT workspace_member_user_id_nn ON org.workspace_member IS 'Requires user id.';
COMMENT ON COLUMN org.workspace_member.org_id IS 'Parent organization.';
COMMENT ON CONSTRAINT workspace_member_org_id_nn ON org.workspace_member IS 'Requires org id.';
COMMENT ON COLUMN org.workspace_member.role IS 'Role in this workspace.';
COMMENT ON CONSTRAINT workspace_member_role_nn ON org.workspace_member IS 'Requires role.';
COMMENT ON COLUMN org.workspace_member.status IS 'Current membership state.';
COMMENT ON CONSTRAINT workspace_member_status_nn ON org.workspace_member IS 'Requires status.';
COMMENT ON COLUMN org.workspace_member.username IS 'Reserved handle for this person.';
COMMENT ON CONSTRAINT workspace_member_username_nn ON org.workspace_member IS 'Requires username.';
COMMENT ON COLUMN org.workspace_member.full_name IS 'Name copied from the account at first join.';
COMMENT ON CONSTRAINT workspace_member_full_name_nn ON org.workspace_member IS 'Requires full name.';
COMMENT ON COLUMN org.workspace_member.display_name IS 'Optional name shown in this workspace.';
COMMENT ON COLUMN org.workspace_member.joined_at IS 'Start of the latest membership.';
COMMENT ON CONSTRAINT workspace_member_joined_at_nn ON org.workspace_member IS 'Requires joined at.';
COMMENT ON COLUMN org.workspace_member.ended_at IS 'Time the person left or was removed.';
COMMENT ON COLUMN org.workspace_member.ended_by IS 'Person who ended the membership.';
COMMENT ON CONSTRAINT workspace_member_pkey ON org.workspace_member IS 'One row per workspace and person.';
COMMENT ON INDEX org.workspace_member_pkey IS 'One row per workspace and person.';
COMMENT ON CONSTRAINT workspace_member_workspace_fkey ON org.workspace_member IS 'Requires the correct parent organization.';
COMMENT ON CONSTRAINT workspace_member_organization_member_fkey ON org.workspace_member IS 'Requires a member of the organization.';
COMMENT ON CONSTRAINT workspace_member_username_key ON org.workspace_member IS 'Reserves usernames even after exit.';
COMMENT ON INDEX org.workspace_member_username_key IS 'Reserves usernames even after exit.';
COMMENT ON CONSTRAINT workspace_member_target_key ON org.workspace_member IS 'Lets the reservation reference the exact member and name.';
COMMENT ON INDEX org.workspace_member_target_key IS 'Lets the reservation reference the exact member and name.';
COMMENT ON CONSTRAINT workspace_member_handle_fkey ON org.workspace_member IS 'Requires the matching user reservation at commit.';
COMMENT ON CONSTRAINT workspace_member_username_check ON org.workspace_member IS 'Requires a lower-case username of 3 to 30 characters.';
COMMENT ON CONSTRAINT workspace_member_full_name_check ON org.workspace_member IS 'Limits full names to 1 to 100 characters.';
COMMENT ON CONSTRAINT workspace_member_display_name_check ON org.workspace_member IS 'Limits display names to 2 to 100 characters.';
COMMENT ON CONSTRAINT workspace_member_role_check ON org.workspace_member IS 'Allows only workspace roles.';
COMMENT ON CONSTRAINT workspace_member_status_check ON org.workspace_member IS 'Checks membership state.';
COMMENT ON CONSTRAINT workspace_member_ended_check ON org.workspace_member IS 'Requires an end time exactly for former members.';
COMMENT ON CONSTRAINT workspace_member_left_check ON org.workspace_member IS 'Only the member can leave voluntarily.';
COMMENT ON INDEX org.workspace_member_user_status_idx IS 'Lists active workspaces for a person.';
COMMENT ON INDEX org.workspace_member_org_user_idx IS 'Finds all workspaces for an organization exit.';

ALTER TABLE org.workspace_handle ADD CONSTRAINT workspace_handle_user_fkey
    FOREIGN KEY (workspace_id, handle, user_target) REFERENCES org.workspace_member (workspace_id, username, user_id) DEFERRABLE INITIALLY DEFERRED;
COMMENT ON CONSTRAINT workspace_handle_user_fkey ON org.workspace_handle IS 'Rejects an orphan user reservation at commit.';
