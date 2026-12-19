-- Change order 1, expand step (TRD 7.2, 7.5). V16 adds membership_username_nn after every writer sets a username.
ALTER TABLE org.membership
    ADD COLUMN username public.citext,
    ADD COLUMN nickname TEXT,
    -- citext regular expressions ignore case, so check the text value (as organization_slug_check does).
    ADD CONSTRAINT membership_username_check
        CHECK (username::text COLLATE "C" ~ '^[a-z0-9]+([._-][a-z0-9]+)*$'
               AND char_length(username::text) BETWEEN 3 AND 32),
    ADD CONSTRAINT membership_nickname_check CHECK (char_length(nickname) BETWEEN 2 AND 100),
    ADD CONSTRAINT membership_org_id_username_key UNIQUE (org_id, username);

-- Only local data exists before P3. Number the rows of each organization by join time.
UPDATE org.membership m
SET username = 'member-' || n.rn
FROM (SELECT org_id, user_id,
             row_number() OVER (PARTITION BY org_id ORDER BY joined_at, user_id) AS rn
      FROM org.membership) n
WHERE m.org_id = n.org_id AND m.user_id = n.user_id;

COMMENT ON COLUMN org.membership.username IS
    'Name of the member inside this organization. Unique in the organization for every status, so it stays reserved after a departure.';
COMMENT ON COLUMN org.membership.nickname IS 'Optional name that the member chose for this organization, in any language.';
COMMENT ON CONSTRAINT membership_username_check ON org.membership IS
    'Allows 3 to 32 lower-case letters and digits, with single dots, underscores or hyphens between them.';
COMMENT ON CONSTRAINT membership_nickname_check ON org.membership IS 'Allows a nickname of 2 to 100 characters.';
COMMENT ON CONSTRAINT membership_org_id_username_key ON org.membership IS
    'Keeps each username unique in an organization, ignoring case, across active and former members.';
COMMENT ON INDEX org.membership_org_id_username_key IS 'Finds a username in an organization and enforces its uniqueness.';
