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
