CREATE TABLE org.user_group
(
    id              UUID CONSTRAINT user_group_id_nn NOT NULL,
    workspace_id    UUID CONSTRAINT user_group_workspace_id_nn NOT NULL,
    handle          public.citext CONSTRAINT user_group_handle_nn NOT NULL,
    name            TEXT CONSTRAINT user_group_name_nn NOT NULL,
    description     TEXT,
    created_by      UUID CONSTRAINT user_group_created_by_nn NOT NULL,
    created_at      TIMESTAMPTZ CONSTRAINT user_group_created_at_nn NOT NULL DEFAULT now(),
    updated_at      TIMESTAMPTZ CONSTRAINT user_group_updated_at_nn NOT NULL DEFAULT now(),
    empty_since     TIMESTAMPTZ,
    CONSTRAINT user_group_pkey PRIMARY KEY (id),
    CONSTRAINT user_group_workspace_key UNIQUE (id, workspace_id),
    CONSTRAINT user_group_workspace_fkey FOREIGN KEY (workspace_id) REFERENCES org.workspace,
    CONSTRAINT user_group_creator_fkey FOREIGN KEY (workspace_id, created_by) REFERENCES org.workspace_member,
    CONSTRAINT user_group_handle_key UNIQUE (workspace_id, handle),
    CONSTRAINT user_group_target_key UNIQUE (workspace_id, handle, id),
    CONSTRAINT user_group_handle_fkey FOREIGN KEY (workspace_id, handle, id) REFERENCES org.workspace_handle (workspace_id, handle, group_target) DEFERRABLE INITIALLY DEFERRED,
    CONSTRAINT user_group_handle_check CHECK (handle::text COLLATE "C" ~ '^[a-z][a-z0-9]*([._-][a-z0-9]+)*$' AND char_length(handle::text) BETWEEN 3 AND 30),
    CONSTRAINT user_group_name_check CHECK (char_length(name) BETWEEN 1 AND 80),
    CONSTRAINT user_group_description_check CHECK (char_length(description) BETWEEN 1 AND 500)
);

GRANT SELECT, INSERT, UPDATE, DELETE ON org.user_group TO comms_app;

COMMENT ON TABLE org.user_group IS 'A named group of people in one workspace.';
COMMENT ON COLUMN org.user_group.id IS 'Permanent group ID.';
COMMENT ON CONSTRAINT user_group_id_nn ON org.user_group IS 'Requires id.';
COMMENT ON COLUMN org.user_group.workspace_id IS 'Workspace that owns this row.';
COMMENT ON CONSTRAINT user_group_workspace_id_nn ON org.user_group IS 'Requires workspace id.';
COMMENT ON COLUMN org.user_group.handle IS 'Reserved group handle.';
COMMENT ON CONSTRAINT user_group_handle_nn ON org.user_group IS 'Requires handle.';
COMMENT ON COLUMN org.user_group.name IS 'Group name.';
COMMENT ON CONSTRAINT user_group_name_nn ON org.user_group IS 'Requires name.';
COMMENT ON COLUMN org.user_group.description IS 'Optional group description.';
COMMENT ON COLUMN org.user_group.created_by IS 'Profile that created this row.';
COMMENT ON CONSTRAINT user_group_created_by_nn ON org.user_group IS 'Requires created by.';
COMMENT ON COLUMN org.user_group.created_at IS 'Time of creation.';
COMMENT ON CONSTRAINT user_group_created_at_nn ON org.user_group IS 'Requires created at.';
COMMENT ON COLUMN org.user_group.updated_at IS 'Time of the latest change.';
COMMENT ON CONSTRAINT user_group_updated_at_nn ON org.user_group IS 'Requires updated at.';
COMMENT ON COLUMN org.user_group.empty_since IS 'When the last member left.';
COMMENT ON CONSTRAINT user_group_pkey ON org.user_group IS 'Identifies one group.';
COMMENT ON INDEX org.user_group_pkey IS 'Identifies one group.';
COMMENT ON CONSTRAINT user_group_workspace_key ON org.user_group IS 'Checks workspace membership of group rows.';
COMMENT ON INDEX org.user_group_workspace_key IS 'Checks workspace membership of group rows.';
COMMENT ON CONSTRAINT user_group_workspace_fkey ON org.user_group IS 'Requires a workspace.';
COMMENT ON CONSTRAINT user_group_creator_fkey ON org.user_group IS 'Requires a creator from this workspace.';
COMMENT ON CONSTRAINT user_group_handle_key ON org.user_group IS 'Reserves one handle per group in a workspace.';
COMMENT ON INDEX org.user_group_handle_key IS 'Reserves one handle per group in a workspace.';
COMMENT ON CONSTRAINT user_group_target_key ON org.user_group IS 'Lets the reservation reference the exact group and handle.';
COMMENT ON INDEX org.user_group_target_key IS 'Lets the reservation reference the exact group and handle.';
COMMENT ON CONSTRAINT user_group_handle_fkey ON org.user_group IS 'Requires a matching group reservation at commit.';
COMMENT ON CONSTRAINT user_group_handle_check ON org.user_group IS 'Requires a lower-case handle of 3 to 30 characters.';
COMMENT ON CONSTRAINT user_group_name_check ON org.user_group IS 'Limits group names to 1 to 80 characters.';
COMMENT ON CONSTRAINT user_group_description_check ON org.user_group IS 'Limits nonempty descriptions to 500 characters.';

ALTER TABLE org.workspace_handle ADD CONSTRAINT workspace_handle_group_fkey
    FOREIGN KEY (workspace_id, handle, group_target) REFERENCES org.user_group (workspace_id, handle, id) DEFERRABLE INITIALLY DEFERRED;
COMMENT ON CONSTRAINT workspace_handle_group_fkey ON org.workspace_handle IS 'Rejects an orphan group reservation at commit.';

CREATE TABLE org.user_group_member
(
    user_group_id   UUID CONSTRAINT user_group_member_user_group_id_nn NOT NULL,
    user_id         UUID CONSTRAINT user_group_member_user_id_nn NOT NULL,
    workspace_id    UUID CONSTRAINT user_group_member_workspace_id_nn NOT NULL,
    added_by        UUID CONSTRAINT user_group_member_added_by_nn NOT NULL,
    added_at        TIMESTAMPTZ CONSTRAINT user_group_member_added_at_nn NOT NULL DEFAULT now(),
    CONSTRAINT user_group_member_pkey PRIMARY KEY (user_group_id, user_id),
    CONSTRAINT user_group_member_group_fkey FOREIGN KEY (user_group_id, workspace_id) REFERENCES org.user_group (id, workspace_id),
    CONSTRAINT user_group_member_member_fkey FOREIGN KEY (workspace_id, user_id) REFERENCES org.workspace_member
);
CREATE INDEX user_group_member_workspace_user_idx ON org.user_group_member (workspace_id, user_id);

GRANT SELECT, INSERT, UPDATE, DELETE ON org.user_group_member TO comms_app;

COMMENT ON TABLE org.user_group_member IS 'People in each user group.';
COMMENT ON COLUMN org.user_group_member.user_group_id IS 'Group this person belongs to.';
COMMENT ON CONSTRAINT user_group_member_user_group_id_nn ON org.user_group_member IS 'Requires user group id.';
COMMENT ON COLUMN org.user_group_member.user_id IS 'Workspace member in the group.';
COMMENT ON CONSTRAINT user_group_member_user_id_nn ON org.user_group_member IS 'Requires user id.';
COMMENT ON COLUMN org.user_group_member.workspace_id IS 'Workspace that owns this row.';
COMMENT ON CONSTRAINT user_group_member_workspace_id_nn ON org.user_group_member IS 'Requires workspace id.';
COMMENT ON COLUMN org.user_group_member.added_by IS 'Person who added the member.';
COMMENT ON CONSTRAINT user_group_member_added_by_nn ON org.user_group_member IS 'Requires added by.';
COMMENT ON COLUMN org.user_group_member.added_at IS 'Time of addition.';
COMMENT ON CONSTRAINT user_group_member_added_at_nn ON org.user_group_member IS 'Requires added at.';
COMMENT ON CONSTRAINT user_group_member_pkey ON org.user_group_member IS 'Prevents duplicate members.';
COMMENT ON INDEX org.user_group_member_pkey IS 'Prevents duplicate members.';
COMMENT ON CONSTRAINT user_group_member_group_fkey ON org.user_group_member IS 'Requires the group in this workspace.';
COMMENT ON CONSTRAINT user_group_member_member_fkey ON org.user_group_member IS 'Requires membership in this workspace.';
COMMENT ON INDEX org.user_group_member_workspace_user_idx IS 'Finds group entries to remove on exit.';
