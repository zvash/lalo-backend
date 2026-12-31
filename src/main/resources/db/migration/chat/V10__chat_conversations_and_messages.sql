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

CREATE TABLE chat.message
(
    conversation_id UUID        CONSTRAINT message_conversation_id_nn NOT NULL,
    seq             BIGINT      CONSTRAINT message_seq_nn             NOT NULL,
    id              UUID        CONSTRAINT message_id_nn              NOT NULL,
    workspace_id          UUID        CONSTRAINT message_workspace_id_nn          NOT NULL,
    kind            TEXT        CONSTRAINT message_kind_nn            NOT NULL,
    sender_id       UUID,
    client_msg_id   UUID,
    body            TEXT,
    system_event    JSONB,
    version         INTEGER     CONSTRAINT message_version_nn         NOT NULL DEFAULT 1,
    created_at      TIMESTAMPTZ CONSTRAINT message_created_at_nn      NOT NULL DEFAULT now(),
    edited_at       TIMESTAMPTZ,
    deleted_at      TIMESTAMPTZ,
    CONSTRAINT message_pkey PRIMARY KEY (conversation_id, seq),
    CONSTRAINT message_conversation_id_id_key UNIQUE (conversation_id, id),
    CONSTRAINT message_client_msg_key UNIQUE (conversation_id, sender_id, client_msg_id),
    CONSTRAINT message_conversation_fkey FOREIGN KEY (conversation_id, workspace_id)
        REFERENCES chat.conversation (id, workspace_id),
    CONSTRAINT message_kind_check CHECK (kind IN ('USER', 'SYSTEM')),
    CONSTRAINT message_user_check CHECK (kind <> 'USER' OR (
        sender_id IS NOT NULL AND client_msg_id IS NOT NULL AND system_event IS NULL
            AND (body IS NULL) = (deleted_at IS NOT NULL))),
    CONSTRAINT message_system_check CHECK (kind <> 'SYSTEM' OR (
        sender_id IS NULL AND client_msg_id IS NULL AND body IS NULL AND system_event IS NOT NULL
            AND edited_at IS NULL AND deleted_at IS NULL)),
    CONSTRAINT message_system_event_check CHECK (system_event IS NULL OR jsonb_typeof(system_event) = 'object'),
    CONSTRAINT message_body_check CHECK (char_length(body) <= 10000),
    CONSTRAINT message_numbers_check CHECK (seq >= 1 AND version >= 1)
) PARTITION BY HASH (conversation_id);

ALTER TABLE chat.message ENABLE ROW LEVEL SECURITY;
CREATE POLICY message_workspace_isolation ON chat.message FOR ALL TO comms_app
    USING (workspace_id = nullif(current_setting('comms.workspace_id', true), '')::uuid)
    WITH CHECK (workspace_id = nullif(current_setting('comms.workspace_id', true), '')::uuid);

GRANT SELECT, INSERT, UPDATE ON chat.message TO comms_app;

COMMENT ON TABLE chat.message IS 'Stores user and system messages in conversation order.';
COMMENT ON COLUMN chat.message.conversation_id IS 'Conversation containing the message and hash partition key.';
COMMENT ON COLUMN chat.message.seq IS 'Message position in the conversation, starting at one.';
COMMENT ON COLUMN chat.message.id IS 'Stable message ID.';
COMMENT ON COLUMN chat.message.workspace_id IS 'Workspace that owns the conversation.';
COMMENT ON COLUMN chat.message.kind IS 'USER for text or SYSTEM for a group event.';
COMMENT ON COLUMN chat.message.sender_id IS 'Author of a user message.';
COMMENT ON COLUMN chat.message.client_msg_id IS 'Client ID used to recognize repeated sends.';
COMMENT ON COLUMN chat.message.body IS 'Plain text of an undeleted user message.';
COMMENT ON COLUMN chat.message.system_event IS 'Structured group event for a system message.';
COMMENT ON COLUMN chat.message.version IS 'Message revision, starting at one.';
COMMENT ON COLUMN chat.message.created_at IS 'Time assigned when the message was posted.';
COMMENT ON COLUMN chat.message.edited_at IS 'Time of the latest edit.';
COMMENT ON COLUMN chat.message.deleted_at IS 'Time the user message was deleted.';

COMMENT ON CONSTRAINT message_conversation_id_nn ON chat.message IS 'Requires a value for conversation_id.';
COMMENT ON CONSTRAINT message_seq_nn ON chat.message IS 'Requires a value for seq.';
COMMENT ON CONSTRAINT message_id_nn ON chat.message IS 'Requires a value for id.';
COMMENT ON CONSTRAINT message_workspace_id_nn ON chat.message IS 'Requires a value for workspace_id.';
COMMENT ON CONSTRAINT message_kind_nn ON chat.message IS 'Requires a value for kind.';
COMMENT ON CONSTRAINT message_version_nn ON chat.message IS 'Requires a value for version.';
COMMENT ON CONSTRAINT message_created_at_nn ON chat.message IS 'Requires a value for created_at.';
COMMENT ON CONSTRAINT message_pkey ON chat.message IS 'Reserves each sequence once per conversation.';
COMMENT ON CONSTRAINT message_conversation_id_id_key ON chat.message IS 'Keeps message IDs unique within a conversation.';
COMMENT ON CONSTRAINT message_client_msg_key ON chat.message IS 'Prevents duplicate sends by the same sender in a conversation.';
COMMENT ON CONSTRAINT message_conversation_fkey ON chat.message IS 'Requires a conversation in the same workspace.';
COMMENT ON CONSTRAINT message_kind_check ON chat.message IS 'Allows only user and system messages.';
COMMENT ON CONSTRAINT message_user_check ON chat.message IS 'Requires sender and client IDs, no event and text only until deletion.';
COMMENT ON CONSTRAINT message_system_check ON chat.message IS 'Requires an event without user data, edits or deletion.';
COMMENT ON CONSTRAINT message_system_event_check ON chat.message IS 'Requires a JSON object for a system event.';
COMMENT ON CONSTRAINT message_body_check ON chat.message IS 'Limits message text to 10000 characters.';
COMMENT ON CONSTRAINT message_numbers_check ON chat.message IS 'Requires positive sequence and version numbers.';

COMMENT ON INDEX chat.message_pkey IS 'Reads conversation history in sequence order.';
COMMENT ON INDEX chat.message_conversation_id_id_key IS 'Finds a message by conversation and message ID.';
COMMENT ON INDEX chat.message_client_msg_key IS 'Finds a repeated send by conversation, sender and client ID.';
COMMENT ON POLICY message_workspace_isolation ON chat.message IS
    'Limits reads and writes to the workspace in comms.workspace_id. An empty scope allows no rows.';

-- Match child keys and indexes by parent ID and inherited checks by name.
DO $$
DECLARE
    parent constant regclass := 'chat.message'::regclass;
    part regclass;
    part_name text;
    r record;
BEGIN
    FOR i IN 0..15 LOOP
        part_name := 'message_p' || lpad(i::text, 2, '0');
        EXECUTE format('CREATE TABLE chat.%I PARTITION OF chat.message FOR VALUES WITH (MODULUS 16, REMAINDER %s)',
                       part_name, i);
        part := format('chat.%I', part_name)::regclass;
        EXECUTE format('ALTER TABLE %s ENABLE ROW LEVEL SECURITY', part);
        EXECUTE format('COMMENT ON TABLE %s IS %L', part,
                       format('Hash remainder %s modulo 16. ', i) || obj_description(parent, 'pg_class'));
        FOR r IN SELECT attname, col_description(parent, attnum) AS description
                 FROM pg_attribute WHERE attrelid = parent AND attnum > 0 AND NOT attisdropped LOOP
            EXECUTE format('COMMENT ON COLUMN %s.%I IS %L', part, r.attname, r.description);
        END LOOP;
        FOR r IN SELECT c.conname, obj_description(p.oid, 'pg_constraint') AS description
                 FROM pg_constraint c JOIN pg_constraint p ON p.conrelid = parent
                    AND (c.conparentid = p.oid OR (c.conparentid = 0 AND c.conname = p.conname))
                 WHERE c.conrelid = part LOOP
            EXECUTE format('COMMENT ON CONSTRAINT %I ON %s IS %L', r.conname, part, r.description);
        END LOOP;
        FOR r IN SELECT i.indexrelid::regclass AS idx, obj_description(h.inhparent, 'pg_class') AS description
                 FROM pg_index i JOIN pg_inherits h ON h.inhrelid = i.indexrelid
                 WHERE i.indrelid = part LOOP
            EXECUTE format('COMMENT ON INDEX %s IS %L', r.idx, r.description);
        END LOOP;
    END LOOP;
END
$$;

-- TRD 11.4. The search rebuild and the nightly reconciliation read USER messages of one workspace by creation time.
-- Creating it on the parent creates it on all 16 partitions.
CREATE INDEX message_workspace_created_idx ON chat.message (workspace_id, created_at, id) WHERE kind = 'USER';

COMMENT ON INDEX chat.message_workspace_created_idx IS
    'Reads user messages of one workspace by creation time for the search index.';

DO $$
DECLARE
    part regclass;
BEGIN
    FOR part IN SELECT inhrelid::regclass FROM pg_inherits WHERE inhparent = 'chat.message_workspace_created_idx'::regclass LOOP
        EXECUTE format('COMMENT ON INDEX %s IS %L', part,
                       obj_description('chat.message_workspace_created_idx'::regclass, 'pg_class'));
    END LOOP;
END
$$;
