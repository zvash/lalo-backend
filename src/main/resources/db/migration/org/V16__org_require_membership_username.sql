-- Keep older writers out while filling any gaps left after V15.
LOCK TABLE org.membership IN ACCESS EXCLUSIVE MODE;
WITH missing AS (
    SELECT org_id, user_id, row_number() OVER (PARTITION BY org_id ORDER BY joined_at, user_id) AS position
    FROM org.membership WHERE username IS NULL
), sizes AS (
    SELECT org_id, count(*) AS total FROM org.membership
    WHERE org_id IN (SELECT org_id FROM missing) GROUP BY org_id
), free AS (
    -- Among N numbers at least as many are free as there are unnamed rows.
    SELECT s.org_id, 'member-' || n AS username,
           row_number() OVER (PARTITION BY s.org_id ORDER BY n) AS position
    FROM sizes s CROSS JOIN LATERAL generate_series(1, s.total) AS numbers(n)
    WHERE NOT EXISTS (SELECT FROM org.membership m
                      WHERE m.org_id = s.org_id AND m.username = ('member-' || n)::public.citext)
)
UPDATE org.membership m SET username = f.username
FROM missing x JOIN free f USING (org_id, position)
WHERE m.org_id = x.org_id AND m.user_id = x.user_id;

ALTER TABLE org.membership ADD CONSTRAINT membership_username_nn NOT NULL username;
COMMENT ON CONSTRAINT membership_username_nn ON org.membership IS
    'Requires a username for every membership, including former members.';
