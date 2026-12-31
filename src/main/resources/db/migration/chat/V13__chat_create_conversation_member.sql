CREATE TABLE chat.conversation_member
(
    conversation_id UUID        CONSTRAINT conversation_member_conversation_id_nn NOT NULL,
    user_id         UUID        CONSTRAINT conversation_member_user_id_nn         NOT NULL,
    workspace_id          UUID        CONSTRAINT conversation_member_workspace_id_nn          NOT NULL,
    role            TEXT        CONSTRAINT conversation_member_role_nn            NOT NULL DEFAULT 'MEMBER',
    status          TEXT        CONSTRAINT conversation_member_status_nn          NOT NULL DEFAULT 'ACTIVE',
    last_read_seq   BIGINT      CONSTRAINT conversation_member_last_read_seq_nn   NOT NULL DEFAULT 0,
    joined_at       TIMESTAMPTZ CONSTRAINT conversation_member_joined_at_nn       NOT NULL DEFAULT now(),
    joined_seq      BIGINT      CONSTRAINT conversation_member_joined_seq_nn      NOT NULL DEFAULT 0,
    added_by        UUID,
    ended_at        TIMESTAMPTZ,
    ended_by        UUID,
    end_reason      TEXT,
    CONSTRAINT conversation_member_pkey PRIMARY KEY (conversation_id, user_id),
    CONSTRAINT conversation_member_conversation_fkey FOREIGN KEY (conversation_id, workspace_id)
        REFERENCES chat.conversation (id, workspace_id),
    CONSTRAINT conversation_member_role_check CHECK (role IN ('CREATOR', 'MEMBER')),
    CONSTRAINT conversation_member_status_check CHECK (status IN ('ACTIVE', 'ENDED')),
    CONSTRAINT conversation_member_end_reason_check
        CHECK (end_reason IN ('LEFT', 'REMOVED_BY_CREATOR', 'LEFT_WORKSPACE')),
    CONSTRAINT conversation_member_ended_check CHECK (
        (status = 'ACTIVE' AND ended_at IS NULL AND ended_by IS NULL AND end_reason IS NULL)
            OR (status = 'ENDED' AND ended_at IS NOT NULL AND end_reason IS NOT NULL)),
    CONSTRAINT conversation_member_actor_check CHECK (
        CASE end_reason
            WHEN 'LEFT' THEN ended_by IS NOT NULL AND ended_by = user_id
            WHEN 'REMOVED_BY_CREATOR' THEN ended_by IS NOT NULL AND ended_by <> user_id
            WHEN 'LEFT_WORKSPACE' THEN ended_by IS NULL
            ELSE ended_by IS NULL
        END),
    CONSTRAINT conversation_member_seq_check CHECK (last_read_seq >= 0 AND joined_seq >= 0)
);

-- TRD 7.3: my conversations and the conversation IDs for search.
CREATE INDEX conversation_member_active_user_idx
    ON chat.conversation_member (workspace_id, user_id) WHERE status = 'ACTIVE';
-- TRD 7.2: at most one active group creator.
CREATE UNIQUE INDEX conversation_member_creator_key
    ON chat.conversation_member (conversation_id) WHERE role = 'CREATOR' AND status = 'ACTIVE';

ALTER TABLE chat.conversation_member ENABLE ROW LEVEL SECURITY;
CREATE POLICY conversation_member_workspace_isolation ON chat.conversation_member FOR ALL TO comms_app
    USING (workspace_id = nullif(current_setting('comms.workspace_id', true), '')::uuid)
    WITH CHECK (workspace_id = nullif(current_setting('comms.workspace_id', true), '')::uuid);

GRANT SELECT, INSERT, UPDATE ON chat.conversation_member TO comms_app;

COMMENT ON TABLE chat.conversation_member IS 'Tracks participation and read progress across joins and exits.';
COMMENT ON COLUMN chat.conversation_member.conversation_id IS 'Conversation the user joined.';
COMMENT ON COLUMN chat.conversation_member.user_id IS 'Current or former participant.';
COMMENT ON COLUMN chat.conversation_member.workspace_id IS 'Workspace that owns the conversation.';
COMMENT ON COLUMN chat.conversation_member.role IS 'Group creator or ordinary member.';
COMMENT ON COLUMN chat.conversation_member.status IS 'ACTIVE during participation and ENDED after exit.';
COMMENT ON COLUMN chat.conversation_member.last_read_seq IS 'Highest sequence marked read by this user, initially zero.';
COMMENT ON COLUMN chat.conversation_member.joined_at IS 'Time the user most recently joined.';
COMMENT ON COLUMN chat.conversation_member.joined_seq IS 'Sequence at the latest join, zero for direct conversations.';
COMMENT ON COLUMN chat.conversation_member.added_by IS 'User who added this member, absent for direct conversations.';
COMMENT ON COLUMN chat.conversation_member.ended_at IS 'Time participation ended.';
COMMENT ON COLUMN chat.conversation_member.ended_by IS 'User who ended participation, absent for workspace exits.';
COMMENT ON COLUMN chat.conversation_member.end_reason IS 'Reason participation ended.';

COMMENT ON CONSTRAINT conversation_member_conversation_id_nn ON chat.conversation_member IS 'Requires a value for conversation_id.';
COMMENT ON CONSTRAINT conversation_member_user_id_nn ON chat.conversation_member IS 'Requires a value for user_id.';
COMMENT ON CONSTRAINT conversation_member_workspace_id_nn ON chat.conversation_member IS 'Requires a value for workspace_id.';
COMMENT ON CONSTRAINT conversation_member_role_nn ON chat.conversation_member IS 'Requires a value for role.';
COMMENT ON CONSTRAINT conversation_member_status_nn ON chat.conversation_member IS 'Requires a value for status.';
COMMENT ON CONSTRAINT conversation_member_last_read_seq_nn ON chat.conversation_member IS 'Requires a value for last_read_seq.';
COMMENT ON CONSTRAINT conversation_member_joined_at_nn ON chat.conversation_member IS 'Requires a value for joined_at.';
COMMENT ON CONSTRAINT conversation_member_joined_seq_nn ON chat.conversation_member IS 'Requires a value for joined_seq.';
COMMENT ON CONSTRAINT conversation_member_pkey ON chat.conversation_member IS 'Keeps one row per participant across repeat joins.';
COMMENT ON CONSTRAINT conversation_member_conversation_fkey ON chat.conversation_member IS 'Requires a conversation in the same workspace.';
COMMENT ON CONSTRAINT conversation_member_role_check ON chat.conversation_member IS 'Allows only creator and member roles.';
COMMENT ON CONSTRAINT conversation_member_status_check ON chat.conversation_member IS 'Allows only active and ended participation.';
COMMENT ON CONSTRAINT conversation_member_end_reason_check ON chat.conversation_member IS 'Distinguishes leaving, creator removal and workspace exit.';
COMMENT ON CONSTRAINT conversation_member_ended_check ON chat.conversation_member IS 'Requires an exit time and reason only for ended participation.';
COMMENT ON CONSTRAINT conversation_member_actor_check ON chat.conversation_member IS 'Requires self for leave, another user for removal and no actor for workspace exit.';
COMMENT ON CONSTRAINT conversation_member_seq_check ON chat.conversation_member IS 'Prevents negative join and read sequences.';

COMMENT ON INDEX chat.conversation_member_pkey IS 'Finds a user in a conversation.';
COMMENT ON INDEX chat.conversation_member_active_user_idx IS 'Lists active conversations for a user in one workspace.';
COMMENT ON INDEX chat.conversation_member_creator_key IS 'Allows at most one active creator per conversation.';
COMMENT ON POLICY conversation_member_workspace_isolation ON chat.conversation_member IS
    'Limits reads and writes to the workspace in comms.workspace_id. An empty scope allows no rows.';
