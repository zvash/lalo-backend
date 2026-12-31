CREATE TABLE chat.conversation
(
    id              UUID        CONSTRAINT conversation_id_nn           NOT NULL,
    workspace_id          UUID        CONSTRAINT conversation_workspace_id_nn       NOT NULL,
    kind            TEXT        CONSTRAINT conversation_kind_nn         NOT NULL,
    name            TEXT,
    status          TEXT        CONSTRAINT conversation_status_nn       NOT NULL DEFAULT 'ACTIVE',
    created_by      UUID        CONSTRAINT conversation_created_by_nn   NOT NULL,
    member_count    INTEGER     CONSTRAINT conversation_member_count_nn NOT NULL,
    user_low        UUID,
    user_high       UUID,
    last_seq        BIGINT      CONSTRAINT conversation_last_seq_nn     NOT NULL DEFAULT 0,
    last_message_at TIMESTAMPTZ,
    created_at      TIMESTAMPTZ CONSTRAINT conversation_created_at_nn   NOT NULL DEFAULT now(),
    updated_at      TIMESTAMPTZ CONSTRAINT conversation_updated_at_nn   NOT NULL DEFAULT now(),
    closed_at       TIMESTAMPTZ,
    CONSTRAINT conversation_pkey PRIMARY KEY (id),
    CONSTRAINT conversation_id_workspace_id_key UNIQUE (id, workspace_id),
    CONSTRAINT conversation_kind_check CHECK (kind IN ('DIRECT', 'GROUP')),
    CONSTRAINT conversation_status_check CHECK (status IN ('ACTIVE', 'CLOSED')),
    CONSTRAINT conversation_direct_check CHECK (kind <> 'DIRECT' OR (
        user_low IS NOT NULL AND user_high IS NOT NULL AND user_low < user_high AND name IS NULL)),
    CONSTRAINT conversation_group_check CHECK (kind <> 'GROUP' OR (
        name IS NOT NULL AND char_length(name) BETWEEN 1 AND 80 AND user_low IS NULL AND user_high IS NULL)),
    CONSTRAINT conversation_direct_state_check CHECK (kind <> 'DIRECT' OR (status = 'ACTIVE' AND member_count = 2)),
    CONSTRAINT conversation_closed_check CHECK (
        (status = 'ACTIVE' AND closed_at IS NULL)
        OR (status = 'CLOSED' AND kind = 'GROUP' AND member_count = 0 AND closed_at IS NOT NULL)),
    CONSTRAINT conversation_counts_check CHECK (member_count >= 0 AND last_seq >= 0)
);

-- CHT-01: one DM for each pair in each workspace.
CREATE UNIQUE INDEX conversation_direct_pair_key
    ON chat.conversation (workspace_id, user_low, user_high) WHERE kind = 'DIRECT';

-- GRP-24: milestone 14 sets closed_at. Milestone 20 finds groups due for purge.
CREATE INDEX conversation_closed_at_idx ON chat.conversation (closed_at) WHERE status = 'CLOSED';

ALTER TABLE chat.conversation ENABLE ROW LEVEL SECURITY;
CREATE POLICY conversation_workspace_isolation ON chat.conversation FOR ALL TO comms_app
    USING (workspace_id = nullif(current_setting('comms.workspace_id', true), '')::uuid)
    WITH CHECK (workspace_id = nullif(current_setting('comms.workspace_id', true), '')::uuid);

GRANT SELECT, INSERT, UPDATE ON chat.conversation TO comms_app;

COMMENT ON TABLE chat.conversation IS 'Stores direct conversations and groups.';
COMMENT ON COLUMN chat.conversation.id IS 'Conversation ID.';
COMMENT ON COLUMN chat.conversation.workspace_id IS 'Workspace that owns the conversation.';
COMMENT ON COLUMN chat.conversation.kind IS 'DIRECT for a pair or GROUP for a named group.';
COMMENT ON COLUMN chat.conversation.name IS 'Group name, absent for direct conversations.';
COMMENT ON COLUMN chat.conversation.status IS 'ACTIVE while open or CLOSED after the last group member leaves.';
COMMENT ON COLUMN chat.conversation.created_by IS 'User who opened the conversation.';
COMMENT ON COLUMN chat.conversation.member_count IS 'Number of active participants.';
COMMENT ON COLUMN chat.conversation.user_low IS 'Smaller user ID of a direct pair in database order.';
COMMENT ON COLUMN chat.conversation.user_high IS 'Larger user ID of a direct pair in database order.';
COMMENT ON COLUMN chat.conversation.last_seq IS 'Latest message sequence, initially zero.';
COMMENT ON COLUMN chat.conversation.last_message_at IS 'Time of the newest message.';
COMMENT ON COLUMN chat.conversation.created_at IS 'Time the conversation opened.';
COMMENT ON COLUMN chat.conversation.updated_at IS 'Time the details last changed, excluding sends.';
COMMENT ON COLUMN chat.conversation.closed_at IS 'Time the last member left the group.';

COMMENT ON CONSTRAINT conversation_id_nn ON chat.conversation IS 'Requires a value for id.';
COMMENT ON CONSTRAINT conversation_workspace_id_nn ON chat.conversation IS 'Requires a value for workspace_id.';
COMMENT ON CONSTRAINT conversation_kind_nn ON chat.conversation IS 'Requires a value for kind.';
COMMENT ON CONSTRAINT conversation_status_nn ON chat.conversation IS 'Requires a value for status.';
COMMENT ON CONSTRAINT conversation_created_by_nn ON chat.conversation IS 'Requires a value for created_by.';
COMMENT ON CONSTRAINT conversation_member_count_nn ON chat.conversation IS 'Requires a value for member_count.';
COMMENT ON CONSTRAINT conversation_last_seq_nn ON chat.conversation IS 'Requires a value for last_seq.';
COMMENT ON CONSTRAINT conversation_created_at_nn ON chat.conversation IS 'Requires a value for created_at.';
COMMENT ON CONSTRAINT conversation_updated_at_nn ON chat.conversation IS 'Requires a value for updated_at.';
COMMENT ON CONSTRAINT conversation_pkey ON chat.conversation IS 'Identifies each conversation.';
COMMENT ON CONSTRAINT conversation_id_workspace_id_key ON chat.conversation IS 'Lets member and message references verify the workspace.';
COMMENT ON CONSTRAINT conversation_kind_check ON chat.conversation IS 'Allows only direct conversations and groups.';
COMMENT ON CONSTRAINT conversation_status_check ON chat.conversation IS 'Allows only active and closed states.';
COMMENT ON CONSTRAINT conversation_direct_check ON chat.conversation IS 'Requires two distinct ordered users and no name for a direct conversation.';
COMMENT ON CONSTRAINT conversation_group_check ON chat.conversation IS 'Requires a group name of 1 to 80 characters and no direct pair.';
COMMENT ON CONSTRAINT conversation_direct_state_check ON chat.conversation IS 'Keeps direct conversations active with two members.';
COMMENT ON CONSTRAINT conversation_closed_check ON chat.conversation IS 'Only empty groups can close and only closed groups have a closing time.';
COMMENT ON CONSTRAINT conversation_counts_check ON chat.conversation IS 'Prevents negative member counts and message sequences.';

COMMENT ON INDEX chat.conversation_pkey IS 'Finds a conversation by ID.';
COMMENT ON INDEX chat.conversation_id_workspace_id_key IS 'Checks references within the workspace.';
COMMENT ON INDEX chat.conversation_direct_pair_key IS 'Keeps one direct conversation per pair in each workspace.';
COMMENT ON INDEX chat.conversation_closed_at_idx IS 'Finds closed groups due for deletion.';
COMMENT ON POLICY conversation_workspace_isolation ON chat.conversation IS
    'Limits reads and writes to the workspace in comms.workspace_id. An empty scope allows no rows.';
