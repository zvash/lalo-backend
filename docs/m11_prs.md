# Milestone 11 — Chat storage and direct messages over REST: PR plan

**PRs 0–4 complete · updated 15 December 2026.** [Q1–Q18](#design-decisions) are answered.
Use [TRD 0.3.15](TRD-changelog.md#0315--2026-12-15) for implementation, including the
[PRD 0.3 changes](TRD-changelog.md#0312--2026-12-15) to V12 and read privacy.
[PR 5](#pr-5--history-with-beforeseq-and-afterseq-cht-08-cht-09) is next.
PRs 5–7 and local acceptance are pending. See the [reports](#reports).

Planning baseline: AGENTS.md; TRD-v3 0.3.10 §6.3, §6.4 (Chat, MemberDirectory), §6.5 (MessagePosted,
ConversationCreated, delivery and retries), §6.6, §7.1–§7.5, §8.3, §8.4, §8.8, §8.9, §9.1, §9.2 (conversation and
message endpoints), §9.4, §9.5, §9.6, §12.3, §12.4, §12.7, §14.8, §14.9, §14.14, §18.1 (TR-07); ADR-004, ADR-005 and
ADR-006 (`docs/adrs/`); ADR-019 and ADR-020 (TRD §19); PRD-v3 CHT-01 to CHT-09, CHT-12, CHT-16, §8, flow F3,
NFR-10, NFR-11; development guide v2 (milestone 11, "Rules for every milestone"); `docs/m10_prs.md` (design decisions,
PR 4, reports); `docs/m4_prs.md` (structure); `docs/platform-handoff.md`; the C4 model (Chat components); current code
on `main` at `cc5817c` (PR #40, `m10/pr07`).

The baseline and the questions describe the original planning inputs. The answers and the updated
steps below govern implementation. [Checks pending at planning time](#checks-pending-at-planning-time)
remain for the named implementation PRs.

## Deliverable

From your request and the development guide:

- **Schema.** Flyway creates `chat.conversation`, `chat.conversation_member` and `chat.message` (hash-partitioned by
  `conversation_id`, 16 partitions) with every CHECK constraint and every unique and partial index of TRD 7.2 and 7.3,
  a comment on every object, and row-level security with the TRD 7.4 policy (**Q1**, **Q10**). `lalo_app` gets only
  the grants it needs and owns nothing.
- **`OrgScope`** sets `lalo.org_id` with transaction scope at the start of every chat transaction (**Q2**).
- **F3 steps 1–4 over REST.** Mehmet finds Ines (member list until milestone 17, **Q16 c**). He opens the DM with
  `POST /v1/orgs/{orgId}/conversations/direct` (get or create, one DM per pair, CHT-01, CHT-02). He sends "Welcome to
  the team!". Both read it with `GET …/conversations/{id}/messages`. `GET …/conversations/{id}` returns one
  conversation.
- **Send exactly as TRD 8.3** (**Q3**, **Q4**): `@NotIdempotent` with database deduplication by `clientMessageId`,
  the conversation lock followed by a shared organization lock, the current-participant check before a stored message is
  returned (TRD 12.3), the sender's `last_read_seq`, and `MessagePosted` with `participantIds`.
  `409 PARTICIPANT_NOT_ACTIVE` for a DM with a removed member (CHT-12).
- **History** with `beforeSeq`, `afterSeq` and `limit` (CHT-08, CHT-09, **Q7**).
- **The production Chat error codes** that this milestone uses (TRD 9.5, **Q8**, **Q9**).
- **`ConversationAccess`** (`activeConversationIds`, `isParticipant`) as Chat's public API (**Q13**).
- **Tests.** 50 parallel sends get sequence numbers 1…50 with no gap and no duplicate. A repeated `clientMessageId`,
  also in parallel, stores one message. A retry after loss of participation returns `404 CONVERSATION_NOT_FOUND`.
  Organization exit gives `403 NOT_A_MEMBER` (**Q11**). A DM pair has exactly one conversation, also under parallel creation. RLS tests run as
  `lalo_app`. Tenant and conversation isolation cases cover the four new operations (**Q12**).
- **Local tools.** `make seed` adds DMs and messages (**Q16**). `dev/http/direct-messages.http` walks through F3
  steps 1–4.

The tables "Deliverable → test" and "Requirement → test" near the end map each point to its test.

## Baseline before PR 1

- `main` is at `cc5817c` with milestones 1–4 and 6–10. The working tree is clean. `docs/` and `AGENTS.md` are ignored
  by Git, so this plan, the TRD edits and the handoff stay on your computer.
- **Chat is empty.** `com.lalo.chat` has only `package-info.java` (`allowedDependencies = identity, organizations,
  organizations :: events, shared`) and the named interface `chat.events`. Search may use `chat` and `chat :: events`.
  Realtime may use `chat :: events`.
- **Shared building blocks:** `ConversationId`, `OrgId`, `UserId`, the `UuidV7` `IdGenerator` bean, `Text.multiLine`
  (CRLF and CR to LF, `Cc` controls except LF and TAB removed, NFC), `@CodePointLength`, `Visibility.orNotFound`,
  `ApiException`, `CommonErrorCode`, `@NotIdempotent(reason)`, `@RateLimited`, `CursorQuery`, `CursorPage`, `WebOrder`.
- **Identity and Organizations:** `@RequiresPermission(Permission.CHAT_USE)` (all three roles have it), the permission
  interceptor at order 100, `CurrentUser`, `MemberDirectory.isActiveMember` and `activeMembers`. The directory reads
  fresh data and needs no transaction. Inside a Chat transaction it uses the same connection.
- **Database:** Flyway versions V1–V11 exist, so the next is **V12**. V1 created schema `chat` and granted `USAGE` to
  `lalo_app`. `dev/postgres/init/01-roles.sql` creates `lalo_app` without `BYPASSRLS`. V9 shows the house style (named
  `NOT NULL` constraints, explicit names, `COMMENT ON` for every object). V6 shows how to copy comments to partitions.
- **Architecture rules:** Chat may not use `@NotTenantScoped`. Every public repository method takes an `OrgId`. JDBC
  only in `internal.store`. Controllers only in `internal.web`, returning DTOs. Web may not use store. Every POST
  declares one retry policy. DTO fields use `UUID` for shared IDs. Public schema names are unique. Error codes are
  unique and 403 codes are reviewed.
- **Tests to reuse:** `@AccessWebTest` (probe tokens, real server, PostgreSQL and Valkey), `MembershipRows`,
  `OwnerJdbc`, `LockWaits`, `OrgLock` (the pattern for a conversation lock fixture), `ProblemAssertions`, `EventRows`,
  `SchemaCommentsIT`, `LogPrivacyIT`, the `Scenario` style of `OrganizationEventsModuleIT`, the real-token context of
  `InvitationFlowIT`.
- **Isolation base from milestone 10:** `TenantIsolationCatalog` (17 cases), an empty `ConversationIsolationCatalog`,
  `ConversationIsolationEngine` (C1–C4 and replay), `ConversationWorld`, `TenantWorld` (Acme and Globex with six
  real-token actors), `StateDigest` (organization, audit and email rows only), and `IsolationSuitesIT` with the nested
  `TenantIsolation` and `ConversationIsolation` suites.
- **Contract:** `api/openapi.json` has 17 operations. Milestone 11 adds four.
- **Rate limits:** the `message-send` policy (10/s and 300/min) is configured. No route uses it.
- **Local tools:** `dev/seed/seed.sh` creates Acme Design and Globex with their members. `dev/http/` has `me`,
  `organizations`, `invitations` and `audit-log`.
- **Not run for this plan:** `make test` and `make verify`. I checked the PostgreSQL facts below on a scratch
  PostgreSQL 16 server and the UUID fact on JDK 21. PR 1 and PR 3 recheck them on PostgreSQL 18 and JDK 25.

---

## Facts that shape the plan

| # | Fact | Consequence |
| --- | --- | --- |
| F1 | `current_setting('lalo.org_id')` without `missing_ok` fails with "unrecognized configuration parameter" on a connection that never set it. | The old TRD 0.3.10 policy can raise an error on unscoped reads (**Q1**). |
| F2 | After a transaction with `set_config('lalo.org_id', …, true)` commits, the same pooled connection returns `''` from `current_setting('lalo.org_id', true)`. `''::uuid` fails. | Use `nullif(current_setting('lalo.org_id', true), '')::uuid`. A fresh and a reused connection then both see no rows (**Q1**). |
| F3 | With that policy: no setting gives 0 rows and "new row violates row-level security policy" on insert. Another organization gives 0 rows, `UPDATE 0` and no row for `FOR UPDATE`. A malformed value fails the statement. | Deny by default, as TRD 7.4 asks. `ChatRowLevelSecurityIT` proves each case as `lalo_app`. |
| F4 | `INSERT … ON CONFLICT (org_id, user_low, user_high) WHERE kind = 'DIRECT' DO NOTHING RETURNING id` works under RLS and returns no row on a conflict. | The unique index handles pair creation. The shared organization lock protects membership (Step 3.2). |
| F5 | Indexes and constraints on the partitioned parent create child objects such as `message_p00_pkey`. `lalo_app` gets "permission denied for table message_p00" without a grant on the child. | Copy comments to the children in the migration, as V6 does. Grant only the parent. |
| F6 | A composite foreign key `(conversation_id, org_id) → conversation (id, org_id)` rejects a message whose organization differs from its conversation, even for the owner. | Required by TRD §7.2 (**Q10 a**). |
| F7 | Java's `UUID.compareTo` compares signed longs. PostgreSQL compares bytes without sign. `8f…` sorts before `10…` in Java and after it in PostgreSQL. Test fixtures use random UUIDv4 user IDs. | Compute `user_low` and `user_high` with `least` and `greatest` in SQL, never in Java. |
| F8 | PostgreSQL `now()` is the transaction start. A send that waited for the lock can get an earlier time than the message before it. | Take the time after the lock (**Q4**). |
| F9 | Hikari allows six connections. Fifty parallel requests reach PostgreSQL six at a time. The others wait in the pool. | Concurrency tests wait for six lock waits, not fifty. |
| F10 | In milestone 11 a DM participant never loses participation while they stay in the organization. Leaving or removal gives `403 NOT_A_MEMBER` at order 100, before Chat runs. | "A retry after lost access returns 404" needs a group row, which only owner SQL can create before milestone 14 (**Q11**). |
| F11 | `TenantIsolationEngine` maps only UUID path and query parameters to resources. The `userId` in the body of `POST …/direct` is never probed. `StateDigest` does not read chat tables. | Extend both (**Q12**). |
| F12 | `ConversationCase.findings` requires one entry for each operation with a `conversations` segment. `ById` with DIRECT needs a `NEVER_JOINED` outsider. A replay expecting `NOT_A_MEMBER` checks 403. Any other code means 404. | Four entries and one replay scenario in milestone 11. Keep Mehmet’s extra membership inside the replay test so the tenant profile checks see only Globex. |
| F13 | TRD 9.5 gives no titles for the Chat codes. The test-only `ProbeErrorCode` uses "We could not find this conversation." and "Some people are not active members of this organization." | **Q9**. Milestone 11 adds no 403 code, so the reviewed 403 list stays the same. |
| F14 | The C4 model says the Conversation Service checks DM users with `MemberDirectory` and sends `ConversationCreated` (DMs) to fan-out. The Message Service checks the other person of a DM. | Matches **Q8** and **Q14**. `make docs` gains the Chat components. |
| F15 | [ADR-019](adrs/ADR-019.md) includes the accepted decision. Only the consequences and review trigger are absent from this copy. | Use the complete [TRD §19 record](TRD-v3.md#adr-019-model-group-conversations-as-a-second-conversation-kind-in-the-chat-module) (**Q18**). |

---

## Where the code goes

TRD 6.3 gives the layout. Keep everything under `internal` package-private where possible.

```text
com.lalo.organizations
  MemberDirectory.java, internal/membership/JdbcMemberDirectory.java    lockActiveOrganization            (PR 2)
  internal/store/OrganizationRepository.java  shared lock alongside the existing writer lock               (PR 2)
com.lalo.chat
  internal/store/ChatWriteAccess.java        lock the organization and recheck CHAT_USE                   (PR 2)
  ConversationAccess.java                    public API for Search (Q13)                                   (PR 2)
  events/ConversationKind.java               DIRECT, GROUP                                                 (PR 2)
  events/MessagePosted.java                  TRD 6.5; toString() without the body                          (PR 2)
  events/ConversationCreated.java            TRD 6.5; name and systemMessage null for a DM (Q14)           (PR 2)
  events/SystemMessage.java, SystemEventType.java   TRD 6.5 shapes, used from milestone 14 (Q14)          (PR 2)
  internal/ChatErrorCode.java                CONVERSATION_NOT_FOUND, PARTICIPANT_NOT_ACTIVE, … (Q8, Q9)    (PR 2)
  internal/store/OrgScope.java               set_config('lalo.org_id', …, true), bound to the transaction (PR 2)
  internal/store/ConversationLock.java       SELECT … FOR UPDATE on the active conversation row            (PR 2)
  internal/store/ConversationRepository.java DM pair, get or create, one conversation, sequence numbers    (PR 2–4)
  internal/store/ConversationMemberRepository.java  participants, own messages read, access lists          (PR 2–4)
  internal/store/MessageRepository.java      stored send, insert, history ranges                           (PR 4, 5)
  internal/store/LockedConversation.java     locked conversation metadata                                  (PR 2)
  internal/message/MessageView.java          stored message returned by the service                         (PR 4)
  internal/conversation/DirectConversationService.java   get or create, one conversation                  (PR 3)
  internal/conversation/JdbcConversationAccess.java      implements ConversationAccess                    (PR 2)
  internal/message/MessageService.java       TRD 8.3                                                       (PR 4)
  internal/message/MessageHistory.java       beforeSeq and afterSeq                                        (PR 5)
  internal/web/ConversationController.java   POST …/direct, GET …/{id}                                     (PR 3)
  internal/web/MessageController.java        POST and GET …/{id}/messages                                  (PR 4, 5)
  internal/web/ChatOpenApiConfiguration.java documents CONVERSATION_NOT_FOUND on …/conversations/{id}…     (PR 3)
  internal/web/*Request, *Response, HistoryQuery, ConversationIds (strict UUID parsing for {id})           (PR 3–5)
src/main/resources/db/migration/chat/
  V12__chat_create_conversation.sql                                                                        (PR 1)
  V13__chat_create_conversation_member.sql                                                                 (PR 1)
  V14__chat_create_message.sql               16 hash partitions, comments copied to the children          (PR 1)
```

Tests:

```text
src/test/java/com/lalo/organizations/MemberDirectoryIT.java  shared lock and transaction lifetime         (PR 2)
src/test/java/com/lalo/chat/
  ChatSchemaIT              constraints, indexes, partitions, owner, grants, RLS flags                     (PR 1)
  ChatRowLevelSecurityIT    deny by default as lalo_app (F1–F3)                                            (PR 1)
  OrgScopeIT                transaction binding, other organization, missing scope                         (PR 2)
  ConversationAccessIT      active IDs, ended and closed rows, cap, other organization                     (PR 2)
  DirectConversationIT      CHT-01, CHT-02, one DM per pair in parallel, one conversation                  (PR 3)
  ChatEventsModuleIT        ConversationCreated and MessagePosted with Scenario                            (PR 3, 4)
  SendMessageIT             CHT-03, CHT-04, CHT-07, CHT-12, validation, 201 and 200                        (PR 4)
  SendConcurrencyIT         50 parallel sends; parallel identical clientMessageId (CHT-06, CHT-07)         (PR 4)
  SendRetryAccessIT         retry after lost participation gives 404; after organization exit 403 (Q11)   (PR 4)
  ChatLogPrivacyIT          message text never in logs at production INFO and local DEBUG (NFR-11)        (PR 4)
  MessageHistoryIT          CHT-08, CHT-09, windows, validation, reading after CHT-12                     (PR 5)
  DirectMessageFlowIT       F3 steps 1–4 with real dev-realm tokens                                        (PR 6)
src/test/java/com/lalo/chat/events/ChatEventsTests          toString() and required fields (Docker-free)   (PR 2)
src/test/java/com/lalo/chat/internal/web/*Tests             request normalization and query rules         (PR 4, 5)
src/test/java/fixture/chat/
  ChatRequests.java         extends AccessRequests: direct, send, history                                  (PR 3)
  ChatRows.java             owner SQL: read rows, group rows for Q11, bulk messages for history tests      (PR 2)
  ChatEventRecorder.java    synchronous test listener that counts Chat events in HTTP tests               (PR 3)
  SendConcurrencyIT uses fixture.db.OwnerJdbc.rollback to hold the row lock as lalo_owner                  (PR 4)
src/test/java/fixture/isolation/
  Resource.A_CONVERSATION, Resource.A_USER, TenantWorld, StateDigest, TenantIsolationEngine, NoData,
  IsolationCase.Tenant.bodyResource (Q12 c)                                                                (PR 3)
  conversation/ChatConversationWorld.java   third organization over HTTP with real tokens (Q12 d)          (PR 3)
src/test/java/com/lalo/TenantIsolationCatalog.java, ConversationIsolationCatalog.java   new entries       (PR 3–5)
dev/seed/seed.sh, dev/http/direct-messages.http, dev/http/http-client.env.json                             (PR 6)
```

## PR order

| PR | Branch | Content | Needs |
| --- | --- | --- | --- |
| 0 | — | **Complete** · [Design decisions](#design-decisions), TRD 0.3.11, 0.3.13 and 0.3.15, changelog, AGENTS.md and guide | — |
| 1 | `m11/pr01` | **Complete** · V12–V14, RLS, grants, comments; schema, RLS and comment tests | 0 |
| 2 | `m11/pr02` | **Complete** · `OrgScope`, conversation and organization locks, repositories, error codes, event records, `ConversationAccess` | 1 |
| 3 | `m11/pr03` | **Complete** · `POST …/direct`, `GET …/{id}`, `ConversationCreated`; Chat isolation worlds and the first cases | 2 |
| 4 | `m11/pr04` | **Complete** · Send (TRD 8.3), `MessagePosted`, concurrency, retry and CHT-12 tests; send isolation cases and replay | 3 |
| 5 | `m11/pr05` | **Complete** · History with `beforeSeq` and `afterSeq`; history isolation cases | 4 |
| 6 | `m11/pr06` | **Complete** · F3 test with real tokens, `make seed`, `dev/http/direct-messages.http` | 5 |
| 7 | `m11/pr07` | **Complete** · Platform handoff, documents, clean local acceptance and reports | all |

Each PR that adds an operation also adds its tenant case, its conversation case and the regenerated
`api/openapi.json` (AGENTS.md). PR 5 could start after PR 3 with owner SQL messages, but the order above is simpler.

**Not in this milestone:** the conversation list, read state, edit and delete (12); the `message-send` rate limit (12,
**Q5**); real-time delivery and F3 steps 5–6 (12, 13); groups and their replay with 404 (14); member search for F3
step 1 (17); `MessageExport` (16).

---

## PR 0 — Decisions (docs only)

### Step 0.1 — Record the answers

**Complete.** [Design decisions](#design-decisions) cover Q1–Q18. See the
[changelog](TRD-changelog.md#0315--2026-12-15) for the affected sections and rollout,
[AGENTS.md](../AGENTS.md#chat-and-direct-messages) for implementation rules and the
[development guide](Lalo_backend_Phase_1_development_guide_v2.md#milestone-11-chat-storage-and-direct-messages-over-rest)
for milestone status. PR 0 changes documentation only.

---

## PR 1 — Chat schema, row-level security and grants

Why first: every later test then runs against deny-by-default tables.

### Step 1.1 — V12 `chat.conversation`

File: `src/main/resources/db/migration/chat/V12__chat_create_conversation.sql`.

```sql
-- TRD 7.2–7.4, ADR-006, ADR-019. One row per DM or group. last_seq is the sequence of this conversation.
CREATE TABLE chat.conversation
(
    id              UUID        CONSTRAINT conversation_id_nn           NOT NULL,
    org_id          UUID        CONSTRAINT conversation_org_id_nn       NOT NULL,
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
    CONSTRAINT conversation_id_org_id_key UNIQUE (id, org_id),                         -- Q10 a
    CONSTRAINT conversation_kind_check CHECK (kind IN ('DIRECT', 'GROUP')),
    CONSTRAINT conversation_status_check CHECK (status IN ('ACTIVE', 'CLOSED')),
    CONSTRAINT conversation_direct_check CHECK (kind <> 'DIRECT' OR (
        user_low IS NOT NULL AND user_high IS NOT NULL AND user_low < user_high AND name IS NULL)),
    CONSTRAINT conversation_group_check CHECK (kind <> 'GROUP' OR (
        name IS NOT NULL AND char_length(name) BETWEEN 1 AND 80 AND user_low IS NULL AND user_high IS NULL)),
    -- TRD 7.2 (Q10 d)
    CONSTRAINT conversation_direct_state_check CHECK (kind <> 'DIRECT' OR (status = 'ACTIVE' AND member_count = 2)),
    CONSTRAINT conversation_closed_check CHECK (
        (status = 'ACTIVE' AND closed_at IS NULL)
        OR (status = 'CLOSED' AND kind = 'GROUP' AND member_count = 0 AND closed_at IS NOT NULL)),
    CONSTRAINT conversation_counts_check CHECK (member_count >= 0 AND last_seq >= 0)
);

-- CHT-01: one DM for each pair in each organization.
CREATE UNIQUE INDEX conversation_direct_pair_key
    ON chat.conversation (org_id, user_low, user_high) WHERE kind = 'DIRECT';

-- GRP-24: milestone 14 sets closed_at. Milestone 20 finds groups due for purge.
CREATE INDEX conversation_closed_at_idx ON chat.conversation (closed_at) WHERE status = 'CLOSED';

ALTER TABLE chat.conversation ENABLE ROW LEVEL SECURITY;                  -- not FORCE (Q1 b)
CREATE POLICY conversation_org_isolation ON chat.conversation FOR ALL TO lalo_app
    USING (org_id = nullif(current_setting('lalo.org_id', true), '')::uuid)
    WITH CHECK (org_id = nullif(current_setting('lalo.org_id', true), '')::uuid);   -- Q1 a

GRANT SELECT, INSERT, UPDATE ON chat.conversation TO lalo_app;        -- DELETE comes in milestone 20 (GRP-24)

COMMENT ON TABLE chat.conversation IS 'Stores one row per direct or group conversation.';
COMMENT ON COLUMN chat.conversation.last_seq IS 'Sequence number of the newest message. Writers lock this row first.';
COMMENT ON COLUMN chat.conversation.closed_at IS 'Time the last member left the group. Empty while active.';
COMMENT ON CONSTRAINT conversation_closed_check ON chat.conversation IS
    'Only an empty group can close. Record its closing time when it closes.';
COMMENT ON INDEX chat.conversation_closed_at_idx IS 'Finds closed groups due for deletion.';
-- … remaining columns, constraints (including named NOT NULL constraints) and indexes
COMMENT ON POLICY conversation_org_isolation ON chat.conversation IS
    'Shows only rows of the organization in lalo.org_id. No value shows no rows.';
```

`char_length` counts code points, as TRD 12.7 asks for group names. `updated_at` changes only with conversation
details (rename in milestone 14). Sends change `last_seq` and `last_message_at`.

### Step 1.2 — V13 `chat.conversation_member`

```sql
CREATE TABLE chat.conversation_member
(
    conversation_id UUID        CONSTRAINT conversation_member_conversation_id_nn NOT NULL,
    user_id         UUID        CONSTRAINT conversation_member_user_id_nn         NOT NULL,
    org_id          UUID        CONSTRAINT conversation_member_org_id_nn          NOT NULL,
    role            TEXT        CONSTRAINT conversation_member_role_nn            NOT NULL DEFAULT 'MEMBER',
    status          TEXT        CONSTRAINT conversation_member_status_nn          NOT NULL DEFAULT 'ACTIVE',
    last_read_seq   BIGINT      CONSTRAINT conversation_member_last_read_seq_nn   NOT NULL DEFAULT 0,
    joined_at       TIMESTAMPTZ CONSTRAINT conversation_member_joined_at_nn       NOT NULL DEFAULT now(),
    joined_seq      BIGINT      CONSTRAINT conversation_member_joined_seq_nn      NOT NULL DEFAULT 0,   -- Q10 b
    added_by        UUID,                                                                               -- Q10 c
    ended_at        TIMESTAMPTZ,
    ended_by        UUID,
    end_reason      TEXT,
    CONSTRAINT conversation_member_pkey PRIMARY KEY (conversation_id, user_id),
    CONSTRAINT conversation_member_conversation_fkey FOREIGN KEY (conversation_id, org_id)
        REFERENCES chat.conversation (id, org_id),                                                      -- Q10 a
    CONSTRAINT conversation_member_role_check CHECK (role IN ('CREATOR', 'MEMBER')),
    CONSTRAINT conversation_member_status_check CHECK (status IN ('ACTIVE', 'ENDED')),
    CONSTRAINT conversation_member_end_reason_check
        CHECK (end_reason IN ('LEFT', 'REMOVED_BY_CREATOR', 'LEFT_ORGANIZATION')),
    CONSTRAINT conversation_member_ended_check CHECK (
        (status = 'ACTIVE' AND ended_at IS NULL AND ended_by IS NULL AND end_reason IS NULL)
            OR (status = 'ENDED' AND ended_at IS NOT NULL AND end_reason IS NOT NULL)),
    -- TRD 7.2 (Q10 d)
    CONSTRAINT conversation_member_actor_check CHECK (
        CASE end_reason
            WHEN 'LEFT' THEN ended_by IS NOT NULL AND ended_by = user_id
            WHEN 'REMOVED_BY_CREATOR' THEN ended_by IS NOT NULL AND ended_by <> user_id
            WHEN 'LEFT_ORGANIZATION' THEN ended_by IS NULL
            ELSE ended_by IS NULL
        END),
    CONSTRAINT conversation_member_seq_check CHECK (last_read_seq >= 0 AND joined_seq >= 0)
);

-- TRD 7.3: my conversations and the conversation IDs for search.
CREATE INDEX conversation_member_active_user_idx
    ON chat.conversation_member (org_id, user_id) WHERE status = 'ACTIVE';
-- TRD 7.2: at most one active group creator.
CREATE UNIQUE INDEX conversation_member_creator_key
    ON chat.conversation_member (conversation_id) WHERE role = 'CREATOR' AND status = 'ACTIVE';
```

RLS, policy `conversation_member_org_isolation`, the same grants and all comments as in Step 1.1. The primary key also
serves the foreign key and the "is X a participant of C" lookup (TRD 7.3).

### Step 1.3 — V14 `chat.message` with 16 partitions

```sql
CREATE TABLE chat.message
(
    conversation_id UUID        CONSTRAINT message_conversation_id_nn NOT NULL,
    seq             BIGINT      CONSTRAINT message_seq_nn             NOT NULL,
    id              UUID        CONSTRAINT message_id_nn              NOT NULL,
    org_id          UUID        CONSTRAINT message_org_id_nn          NOT NULL,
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
    CONSTRAINT message_conversation_fkey FOREIGN KEY (conversation_id, org_id)
        REFERENCES chat.conversation (id, org_id),                                                      -- Q10 a
    CONSTRAINT message_kind_check CHECK (kind IN ('USER', 'SYSTEM')),
    CONSTRAINT message_user_check CHECK (kind <> 'USER' OR (
        sender_id IS NOT NULL AND client_msg_id IS NOT NULL AND system_event IS NULL
            AND (body IS NULL) = (deleted_at IS NOT NULL))),
    CONSTRAINT message_system_check CHECK (kind <> 'SYSTEM' OR (
        sender_id IS NULL AND client_msg_id IS NULL AND body IS NULL AND system_event IS NOT NULL
            AND edited_at IS NULL AND deleted_at IS NULL)),
    CONSTRAINT message_system_event_check CHECK (system_event IS NULL OR jsonb_typeof(system_event) = 'object'),
    -- TRD 7.2 (Q10 d)
    CONSTRAINT message_body_check CHECK (char_length(body) <= 10000),
    CONSTRAINT message_numbers_check CHECK (seq >= 1 AND version >= 1)
) PARTITION BY HASH (conversation_id);

ALTER TABLE chat.message ENABLE ROW LEVEL SECURITY;
CREATE POLICY message_org_isolation ON chat.message FOR ALL TO lalo_app
    USING (org_id = nullif(current_setting('lalo.org_id', true), '')::uuid)
    WITH CHECK (org_id = nullif(current_setting('lalo.org_id', true), '')::uuid);
GRANT SELECT, INSERT, UPDATE ON chat.message TO lalo_app;   -- the parent only; no child privileges (F5)

COMMENT ON TABLE chat.message IS 'Stores user and system messages in conversation order.';
-- … every column, constraint, the policy

-- Children: message_p00 … message_p15. RLS on each child as a second guard (Q1 c). Then copy every comment.
DO $$
DECLARE
    parent constant regclass := 'chat.message'::regclass;
    part regclass;
    r record;
BEGIN
    FOR i IN 0..15 LOOP
        EXECUTE format('CREATE TABLE chat.%I PARTITION OF chat.message FOR VALUES WITH (MODULUS 16, REMAINDER %s)',
                       'message_p' || lpad(i::text, 2, '0'), i);
        part := format('chat.%I', 'message_p' || lpad(i::text, 2, '0'))::regclass;
        EXECUTE format('ALTER TABLE %s ENABLE ROW LEVEL SECURITY', part);
        EXECUTE format('COMMENT ON TABLE %s IS %L', part,
                       format('Messages in hash partition %s of 16. ', i) || obj_description(parent, 'pg_class'));
        -- columns, constraints and indexes: the same three loops as iam.copy_security_audit_comments (V6)
    END LOOP;
END
$$;
```

The partition key `conversation_id` is part of the primary key and of both unique constraints, as PostgreSQL requires.
Every message query names `conversation_id`, so PostgreSQL reads one partition.

### Step 1.4 — Comment checks for policies

`SchemaCommentsIT` gains one branch: every row of `pg_policy` on a table in the seven checked schemas needs
`obj_description(oid, 'pg_policy')`. The query already includes partitions (`relkind 'r'`).

### Step 1.5 — Tests

`ChatSchemaIT` (as `lalo_owner`, each case in a rolled-back transaction with `OwnerJdbc.rollback`):

| Test | Checks |
| --- | --- |
| `TRD 7.2: each CHECK constraint rejects a bad row` | Parameterized: DM without `user_high`, DM with `user_low = user_high` or reversed, DM with a name, group with 0 or 81 code points, group with `user_low`, bad kind, status, role and end reason, ENDED without `ended_at`, ACTIVE with `end_reason`, LEFT with NULL or another actor, REMOVED_BY_CREATOR with NULL or self, LEFT_ORGANIZATION with an actor, USER without sender or `client_msg_id`, USER deleted with a body, SYSTEM with a body, edit or deletion, CLOSED DM, wrong DM count, negative counters, `system_event` as an array, `seq` 0, `version` 0, 10,001 code points. Each names the expected constraint. A good DM, group, USER and SYSTEM row pass. |
| `GRP-24: only empty groups can close` | Reject ACTIVE rows with `closed_at` and CLOSED groups with members or a missing time. Accept a CLOSED group with zero members and a timestamp. Check `conversation_closed_at_idx` and its predicate. |
| `CHT-01: one DM row for each pair in each organization` | Same pair again fails on `conversation_direct_pair_key`. Same pair in another organization and two groups pass. |
| `TRD 7.2: at most one active group creator` | A second active CREATOR fails. An ENDED creator plus a new one passes. |
| `CHT-07: one message for each sender and clientMessageId in a conversation` | Repeat fails on `message_client_msg_key`. Same ID in another conversation or from the other sender passes. SYSTEM rows with NULL IDs never collide. |
| `NFR-10: child rows cannot name another organization` | Member and message rows with a different `org_id` fail on the composite keys (Q10 a). |
| `ADR-004: 16 hash partitions` | `chat.message` has exactly 16 children with `FOR VALUES WITH (modulus 16, remainder 0…15)` and no default partition. |
| `TRD 7.3: indexes` | `pg_get_indexdef` matches the expected column lists and predicates on the parents and on every child. |
| `TRD 7.4: owner, grants and RLS` | `lalo_owner` owns the 3 parents and 16 children. `lalo_app` owns nothing and has no `BYPASSRLS`. `lalo_app` has SELECT, INSERT and UPDATE on the parents and nothing else, and no privilege on any child. `relrowsecurity` is true and `relforcerowsecurity` false on all 19 tables. Each parent has exactly one policy, `FOR ALL`, role `lalo_app`, with the `nullif` expression. |
| Flyway | Versions 12, 13 and 14 applied in order. |

`ChatRowLevelSecurityIT` (plain JDBC as `lalo_app`; `lalo_owner` inserts rows for organizations A and B):

| Test | Checks |
| --- | --- |
| `TRD 7.4: a connection without lalo.org_id sees no chat rows` | 0 rows from all three tables. An insert fails with SQL state 42501 (F1, F3). |
| `TRD 7.4: a reused connection after a scoped transaction sees no rows` | One connection: scoped transaction for A commits or rolls back, then the next transaction reads 0 rows without an error (F2). |
| `TRD 7.4: another organization sees none of these rows` | Scope B: 0 rows of A; `UPDATE` changes 0 rows; `FOR UPDATE` returns nothing; an insert with A's `org_id` fails; a join from message to conversation returns nothing. |
| `TRD 7.4: the scoped organization sees only its rows` | Scope A: A's rows only. |
| `TRD 7.4: a malformed scope fails` | Error, no rows. |
| `TRD 7.4: partitions are not reachable directly` | `select … from chat.message_p00` gives permission denied. |
| `TRD 7.4: scope outside a transaction ends with the statement` | In autocommit, `set_config(…, true)` has no effect on the next statement. This is why `OrgScope` requires a transaction. |

Proof:

```bash
make it T=ChatSchemaIT && make it T=ChatRowLevelSecurityIT && make it T=SchemaCommentsIT
DOCKER_HOST=tcp://127.0.0.1:9 make test
```

---

## PR 2 — Scope, lock, repositories, error codes, events and `ConversationAccess`

### Step 2.1 — `OrgScope` (Q2)

```java
package com.lalo.chat.internal.store;

/** TRD 7.4: binds one organization to the current transaction and sets lalo.org_id for that transaction. */
@Component
public class OrgScope {
    private static final Object KEY = OrgScope.class;
    private final JdbcClient jdbc;

    OrgScope(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    /** Call first in every chat transaction. The same organization again does nothing. */
    public void enter(OrgId org) {
        if (!TransactionSynchronizationManager.isActualTransactionActive()
                || !TransactionSynchronizationManager.isSynchronizationActive())
            throw new IllegalStateException("Chat data needs a transaction");
        var bound = (OrgId) TransactionSynchronizationManager.getResource(KEY);
        if (bound != null) {
            if (!bound.equals(org)) throw new IllegalStateException("One organization per chat transaction");
            return;
        }
        // SET LOCAL cannot take a bind parameter. set_config(…, true) has the same transaction scope.
        jdbc.sql("select set_config('lalo.org_id', ?, true)").param(org.value().toString()).query(String.class).single();
        TransactionSynchronizationManager.bindResource(KEY, org);
        TransactionSynchronizationManager.registerSynchronization(new Binding(org)); // unbinds on suspend and completion
    }

    /** Every repository method calls this before SQL, so a missing scope fails loudly instead of reading nothing. */
    void require(OrgId org) {
        if (!org.equals(TransactionSynchronizationManager.getResource(KEY)))
            throw new IllegalStateException("Enter the organization scope first");
    }
}
```

`Binding` implements `TransactionSynchronization`: `suspend()` unbinds, `resume()` binds again and `afterCompletion`
unbinds. A nested `REQUIRES_NEW` transaction therefore starts without a scope.

### Step 2.2 — `ConversationLock` and repositories

```java
/** ADR-006: every write to a conversation takes this lock first. Empty for missing, closed, foreign or hidden rows. */
public Optional<LockedConversation> lock(OrgId org, ConversationId id) {
    scope.require(org);
    return jdbc.sql("""
            select id, kind, last_seq from chat.conversation
            where id = :id and org_id = :org and status = 'ACTIVE'
            for update
            """).param("id", id.value()).param("org", org.value()).query(LockedConversation.class).optional();
}
```

Every Chat repository method takes an `OrgId` (ArchUnit), calls `scope.require(org)` and filters `org_id = :org` in SQL in
addition to RLS (TRD 12.4, query layer). PR 2 adds the methods that `ConversationAccess` needs. PRs 3–5 add the rest.

**Shared organization lock (Q3).** Add `boolean lockActiveOrganization(OrgId org)` to
`MemberDirectory`. Implement it on `JdbcMemberDirectory` with
`@Transactional(propagation = Propagation.MANDATORY)`. Use the caller’s write transaction and
connection. Only `OrganizationRepository` runs this SQL. Return true for a row and false for
no row. Leave the existing `lock` method for writers unchanged.

```sql
select id from org.organization where id = :org and status = 'ACTIVE' for share
```

In Chat, inject `OrgScope`, the directory and `AccessPolicy` into `ChatWriteAccess`. Match the order in
`MembershipService.lockAndCheck`. Run the check in a separate statement so it sees any exit that
committed while waiting. Identity handles hidden organizations (404) and ended memberships (403).

```java
public void lockAndCheck(OrgId org, UserId caller) {
    scope.require(org);
    boolean locked = directory.lockActiveOrganization(org);
    access.check(caller, org, Permission.CHAT_USE);
    if (!locked) throw new IllegalStateException("Missing organization lock");
}
```

For sends, take the conversation lock first. For opens, take only the shared organization lock.
Hold locks to commit or rollback. Never upgrade the shared lock. Organization writers take
`FOR NO KEY UPDATE` and never lock a conversation. Both locks are local to PostgreSQL (§8.3).

### Step 2.3 — `ChatErrorCode` (Q8, Q9)

```java
package com.lalo.chat.internal;

public enum ChatErrorCode implements ErrorCode {
    CONVERSATION_NOT_FOUND(404, "We could not find this conversation."),
    PARTICIPANT_NOT_ACTIVE(409, "This person is no longer a member of this organization."),
    NOT_ACTIVE_MEMBERS(422, "Some people are not active members of this organization.");
    // code(), httpStatus(), title() as in OrganizationsErrorCode
}
```

`ErrorCodeCatalogTests` picks the enum up. No new 403 code.

### Step 2.4 — Event records (Q14)

```java
package com.lalo.chat.events;

/** TRD 6.5. participantIds were read under the conversation lock. Never log the body. */
public record MessagePosted(UUID messageId, ConversationId conversationId, OrgId orgId, long seq, int version,
        UserId senderId, List<UserId> participantIds, String body, Instant createdAt) {
    public MessagePosted {
        // requireNonNull for every field; seq >= 1; version >= 1; participantIds contains senderId
        participantIds = List.copyOf(participantIds);
    }

    @Override
    public String toString() {
        return "MessagePosted[messageId=" + messageId + ", conversationId=" + conversationId.value() + ", orgId="
                + orgId.value() + ", seq=" + seq + ", version=" + version + ", participants=" + participantIds.size()
                + ", body=<redacted>]";
    }
}

public record ConversationCreated(ConversationId conversationId, OrgId orgId, ConversationKind kind,
        @Nullable String name, UserId creatorId, List<UserId> memberIds, @Nullable SystemMessage systemMessage) {}
        // Copy memberIds with List.copyOf. Redact name in toString().
public record SystemMessage(UUID messageId, long seq, SystemEventType type, @Nullable UserId actorId,
        List<UserId> userIds, @Nullable String name, Instant createdAt) {}   // Copy userIds. Redact name.
public enum SystemEventType { GROUP_CREATED, MEMBERS_ADDED, MEMBER_REMOVED, MEMBER_LEFT, MEMBER_LEFT_ORGANIZATION,
        CREATOR_CHANGED, GROUP_RENAMED }
public enum ConversationKind { DIRECT, GROUP }
```

`ChatEventsTests` (Docker-free): `toString()` contains no body or name canary; null and range checks.

### Step 2.5 — `ConversationAccess` (Q13)

```java
package com.lalo.chat;

/** Chat's read API for other modules (TRD 6.4, ADR-020). Reads current data on every call. Callers check
 *  AccessPolicy first: this API does not check organization membership. */
public interface ConversationAccess {
    int MAX_IDS = 10_000;

    /** Active conversations with an active row for this user, newest activity first, at most MAX_IDS. */
    List<ConversationId> activeConversationIds(OrgId orgId, UserId userId);

    boolean isParticipant(OrgId orgId, UserId userId, ConversationId conversationId);
}
```

```sql
select c.id
from chat.conversation_member m
join chat.conversation c on c.id = m.conversation_id and c.org_id = m.org_id
where m.org_id = :org and m.user_id = :user and m.status = 'ACTIVE' and c.status = 'ACTIVE'
order by c.last_message_at desc nulls last, c.id desc
limit :max
```

`JdbcConversationAccess` runs each call in a read-only transaction and calls `scope.enter(org)` first. It uses the
partial index `conversation_member_active_user_idx`.

### Step 2.6 — Tests

| Class | Tests |
| --- | --- |
| `MemberDirectoryIT` | Reject calls outside a transaction. Return false for hidden and unknown organizations. Two connections can hold shared locks together. A writer for that organization waits for both to finish, one by commit and one by rollback. A writer for a different organization proceeds. |
| `OrgScopeIT` | Outside a transaction: `IllegalStateException`. Inside: `current_setting` equals the organization; a second `enter` with it does nothing; another organization fails. A repository call without `enter` fails with "Enter the organization scope first", not an empty result. After commit or rollback the next transaction on the same connection is unscoped. A nested `REQUIRES_NEW` starts unscoped and the outer scope is back after it. |
| `ConversationAccessIT` | DMs of the user, newest first, conversations without messages last. ENDED group rows and CLOSED groups are excluded (owner SQL through `ChatRows`). A user in two organizations sees only the requested one. `isParticipant` for active, ended, closed, foreign and unknown. The cap: 10,001 rows from `generate_series` give exactly 10,000 and leave out the oldest. A call inside a caller transaction scoped to another organization fails. |
| `ModularityTests`, `ArchitectureTests` | Unchanged rules pass with the new packages (`make test`). |

Proof:

```bash
DOCKER_HOST=tcp://127.0.0.1:9 make test
make it T=MemberDirectoryIT && make it T=OrgScopeIT && make it T=ConversationAccessIT
```

---

## PR 3 — Open a DM and read one conversation

### Step 3.1 — Endpoints (Q6, Q8)

```java
@RestController
class ConversationController {
    @Operation(description = "CHT-01: returns your DM with this person, or creates it.")
    @ApiResponse(responseCode = "201", description = "A new DM. Location points to it.", useReturnTypeSchema = true)
    @ApiResponse(responseCode = "200", description = "The existing DM.", useReturnTypeSchema = true)
    @RequiresPermission(Permission.CHAT_USE)
    @NotIdempotent(reason = "Get or create. The unique pair index returns the same DM on every repeat.")
    @PostMapping(path = "/v1/orgs/{orgId}/conversations/direct", consumes = MediaType.APPLICATION_JSON_VALUE)
    ResponseEntity<ConversationResponse> direct(
            CurrentUser me, @PathVariable UUID orgId, @Valid @RequestBody CreateDirectRequest request) {
        var opened = conversations.openDirect(new OrgId(orgId), me.userId(), new UserId(request.userId()));
        var body = ConversationResponse.of(opened.conversation());
        return opened.created()
                ? ResponseEntity.created(URI.create("/v1/orgs/" + orgId + "/conversations/" + body.id())).body(body)
                : ResponseEntity.ok(body);
    }

    @RequiresPermission(Permission.CHAT_USE)
    @GetMapping("/v1/orgs/{orgId}/conversations/{id}")
    ConversationResponse get(CurrentUser me, @PathVariable UUID orgId,
            @Parameter(schema = @Schema(type = "string", format = "uuid")) @PathVariable String id) {
        return ConversationResponse.of(conversations.get(new OrgId(orgId), me.userId(), ConversationIds.parse(id)));
    }
}

record CreateDirectRequest(@NotNull UUID userId) {}

/** Q6 b. Milestone 12 adds unreadCount, the preview and the other person's name. */
record ConversationResponse(UUID id, ConversationKind kind, Instant createdAt, long lastSeq, @Nullable Instant lastMessageAt,
        long lastReadSeq, @Nullable UUID otherUserId) {}
```

`ConversationIds.parse` accepts only a hyphenated UUID and otherwise gives `400 VALIDATION_FAILED` on `id` with
`INVALID_FORMAT`, like `InvitationController.parseId`. `ChatOpenApiConfiguration` adds `404 CONVERSATION_NOT_FOUND` to
every operation with `/conversations/{id}`. The DM operation documents the Q8 errors.

### Step 3.2 — `DirectConversationService`

```java
@Transactional(isolation = Isolation.READ_COMMITTED)
public Opened openDirect(OrgId org, UserId caller, UserId other) {
    scope.enter(org);
    if (caller.equals(other)) throw selfDirect();                                           // Q8 c
    writeAccess.lockAndCheck(org, caller);
    var existing = conversations.findDirect(org, caller, other);   // least() and greatest() in SQL (F7)
    if (existing.isPresent()) return Opened.existing(existing.get());                     // Q8 b
    if (!directory.isActiveMember(org, other)) throw notActive();                           // CHT-01, CHT-02, Q8 a
    var id = new ConversationId(ids.generateId());
    if (conversations.insertDirect(org, id, caller, other)) {      // ON CONFLICT … DO NOTHING RETURNING id (F4)
        members.insertDirectPair(org, id, caller, other);          // MEMBER, ACTIVE, last_read_seq 0 (Q10 b, c)
        events.publishEvent(new ConversationCreated(id, org, ConversationKind.DIRECT, null, caller,
                members.activeIds(org, id), null));                                                 // Q14 b
        return Opened.created(conversations.view(org, id, caller).orElseThrow());
    }
    return Opened.existing(Visibility.orNotFound(
            conversations.findDirect(org, caller, other), ChatErrorCode.CONVERSATION_NOT_FOUND));   // a parallel insert won
}

@Transactional(readOnly = true)
public ConversationView get(OrgId org, UserId caller, ConversationId id) {
    scope.enter(org);
    return Visibility.orNotFound(conversations.view(org, id, caller), ChatErrorCode.CONVERSATION_NOT_FOUND);
}
```

```sql
insert into chat.conversation (id, org_id, kind, created_by, member_count, user_low, user_high, created_at, updated_at)
values (:id, :org, 'DIRECT', :caller, 2, least(:caller, :other), greatest(:caller, :other),
        clock_timestamp(), clock_timestamp())
on conflict (org_id, user_low, user_high) where kind = 'DIRECT' do nothing
returning id
```

At READ COMMITTED a losing insert waits for the winner and then does nothing. The next statement sees the committed
row. If the winner rolls back, the waiting insert wins. Only the winner publishes `ConversationCreated`.

`findDirect` uses the same visibility rules as `view`. The latter joins the ACTIVE conversation with the caller's ACTIVE row. It returns empty for a missing,
closed or foreign conversation and for a non-participant. For a DM it also reads the other participant.

### Step 3.3 — Tests

`DirectConversationIT` (`@AccessWebTest`, users and memberships through `MembershipRows`, DMs through the API):

| Test | Checks |
| --- | --- |
| `CHT-01: the first request creates the DM` | 201, `Location`, body fields; one conversation row and two member rows (MEMBER, ACTIVE, `last_read_seq` 0, `joined_seq` 0). |
| `CHT-01: both people get the same DM again` | 200 from either side with the same `id`. No new rows. |
| `CHT-01: parallel requests from both people create one DM` | 20 parallel requests, 10 from each side: one 201, nineteen 200, one `id`, one row, two member rows, one `ConversationCreated` (`ChatEventRecorder`). |
| `CHT-01: a DM with an inactive member is refused` | Never joined, LEFT, REMOVED, unknown ID: 422 `NOT_ACTIVE_MEMBERS` without IDs, identical for all four, and no rows. |
| `CHT-02: a user of another organization looks like an unknown user` | Same status, headers and normalized body as a random ID. |
| `CHT-12: an existing DM stays available after the other person left` | 200 with the same ID and no event. |
| Exit races an open | Commit an exit while the open waits on the organization. Caller exit gives 403. Peer exit gives 422 for a new pair or 200 for an existing DM. No new rows or event. If opening wins, exit waits through commit. |
| `CHT-01: no DM with yourself` | 400 `VALIDATION_FAILED` on `userId`, reason `SELF`, “Choose another person.” |
| Validation | Missing `userId`: `NOT_NULL`. Malformed: `INVALID_FORMAT`. Wrong media type: 415. |
| `CHT-10: a participant reads one DM` | 200 with `kind`, `otherUserId`, `lastSeq` 0, `lastMessageAt` null, `lastReadSeq` 0. |
| `NFR-10: a non-participant gets the same 404 as for a missing conversation` | An active Member and an Owner who are not in the DM; a conversation of another organization under this path. |
| Path rules | Malformed `id`: 400 on `id`. Former organization member: `403 NOT_A_MEMBER` before any Chat lookup. |

`ChatEventsModuleIT` (`@ApplicationModuleTest`, `Scenario`): `openDirect` publishes one `ConversationCreated` with
kind DIRECT, null name and system message, the creator and both members. An existing DM publishes nothing.

### Step 3.4 — Isolation (Q12)

- Use `A_CONVERSATION` (404, `CONVERSATION_NOT_FOUND`) for path IDs and `A_USER` (422, `NOT_ACTIVE_MEMBERS`)
  for the direct-open body. Use Ines in Acme and Sara in Globex. Keep 404 as the default for existing
  resources. Pass the expected status to `NoData.hidden` for both replies and preserve all privacy checks.
- `TenantWorld`: Ahmed opens a DM with Ines in Acme (`resourcesA`). Gus opens a DM with Ahmed in Globex
  (`resourcesB`). PR 4 adds a canary message to the Acme DM.
- Check that `/userId` resolves to a UUID in the sample and schema. Add negative fixtures for a missing
  mapping and a bad pointer. Have both Owners compare foreign and unknown targets under Globex for
  identical `422 NOT_ACTIVE_MEMBERS` without IDs. Keep 404 for conversation paths.
- `StateDigest.snapshot` also reads `chat.conversation`, `chat.conversation_member` and `chat.message` as `lalo_owner`.
- `IsolationCase.Tenant.bodyResource(pointer, resource)` and P4 and P5 for body IDs (Q12 c).
- `ChatConversationWorld` builds "Initech Lab <run>" over HTTP with real tokens: Olivia (Owner), Ines (Member), Ahmed
  (promoted to Owner, the `NEVER_JOINED` outsider). Olivia opens a DM with
  Ines. `digest()` hashes this organization's chat rows as `lalo_owner`.
- `IsolationSuitesIT` builds the chat world in the outer `@BeforeAll` after `TenantWorld`. The nested
  `ConversationIsolation` suite runs `byId` for every ById case inside `engine.unchanged(…)` (C1, C4).

```java
// TenantIsolationCatalog
tenant("POST /v1/orgs/{orgId}/conversations/direct")
        .body(Map.of("userId", "0193a2c4-3333-7000-8000-0123456789ab"))
        .bodyResource("/userId", A_USER),                                        // Q12 c, 422 NOT_ACTIVE_MEMBERS
tenant("GET /v1/orgs/{orgId}/conversations/{id}").resource("id", A_CONVERSATION),

// ConversationIsolationCatalog
new NoConversation("POST /v1/orgs/{orgId}/conversations/direct",
        "CHT-01: creates or returns only the caller's own DM. The request has no conversation ID."),
new ById("GET /v1/orgs/{orgId}/conversations/{id}", Set.of(Kind.DIRECT), null),
```

Proof:

```bash
make openapi     # two new operations; oasdiff against the release baseline passes
DOCKER_HOST=tcp://127.0.0.1:9 make test              # both catalogs match the committed contract
make it T=DirectConversationIT && make it T=ChatEventsModuleIT && make it T=IsolationSuitesIT
```

---

## PR 4 — Send a message (TRD 8.3)

### Step 4.1 — Request and response (Q6 d, e)

```java
record SendMessageRequest(
        @NotNull UUID clientMessageId,
        @Schema(maxLength = 10_000) @NotBlank @CodePointLength(max = 10_000) String text) {
    SendMessageRequest {
        text = Text.multiLine(text);   // TRD 12.7: LF line ends, no Cc controls except LF and TAB, NFC, spacing kept
    }

    @Override
    public String toString() {
        return "SendMessageRequest[clientMessageId=" + clientMessageId + ", text=<redacted>]";
    }
}

record MessageResponse(UUID id, long seq, MessageKind kind, @Nullable UUID senderId, @Nullable UUID clientMessageId,
        @Nullable String text, int version, Instant createdAt, @Nullable Instant editedAt,
        @Nullable Instant deletedAt) {}   // toString() without text; MessageKind is USER or SYSTEM
```

### Step 4.2 — Controller

```java
@RequiresPermission(Permission.CHAT_USE)
@NotIdempotent(reason = "clientMessageId deduplicates sends in the database (TRD 8.3).")
@PostMapping(path = "/v1/orgs/{orgId}/conversations/{id}/messages", consumes = MediaType.APPLICATION_JSON_VALUE)
ResponseEntity<MessageResponse> send(CurrentUser me, @PathVariable UUID orgId,
        @Parameter(schema = @Schema(type = "string", format = "uuid")) @PathVariable String id,
        @Valid @RequestBody SendMessageRequest request) {
    var sent = messages.send(new OrgId(orgId), me.userId(), ConversationIds.parse(id), request.toNew());
    return ResponseEntity.status(sent.created() ? HttpStatus.CREATED : HttpStatus.OK).body(MessageResponse.of(sent.message()));
}
```

No `@RateLimited` in milestone 11 (**Q5**). The operation documents 409 `PARTICIPANT_NOT_ACTIVE` and, from Q17 c, that
clients send UTF-8 without escaping non-ASCII.

### Step 4.3 — `MessageService` in one transaction (Q3 B)

```java
@Transactional(isolation = Isolation.READ_COMMITTED)
public Sent send(OrgId org, UserId sender, ConversationId id, NewMessage message) {
    scope.enter(org);
    var locked = lock.lock(org, id).orElseThrow(() -> new ApiException(CONVERSATION_NOT_FOUND));
    writeAccess.lockAndCheck(org, sender);  // shared organization lock, then a fresh CHAT_USE check
    var participants = members.activeIds(org, id);
    if (!participants.contains(sender)) throw new ApiException(CONVERSATION_NOT_FOUND);

    var stored = messages.findSent(org, id, sender, message.clientMessageId());
    if (stored.isPresent()) return Sent.existing(stored.get());

    if (locked.kind() == DIRECT) {
        var other = otherParticipant(participants, sender);  // require exactly two distinct users
        if (!directory.isActiveMember(org, other))
            throw new ApiException(PARTICIPANT_NOT_ACTIVE, "You can still read your messages.", Map.of(), null);
    } else {
        participants = activeInOrganization(org, participants);
    }
    var next = conversations.allocate(org, id);
    var row = messages.insertUser(org, id, ids.generateId(), next, sender, message);
    members.markOwnMessageRead(org, id, sender, next.seq());
    events.publishEvent(new MessagePosted(row.id(), id, org, row.seq(), 1, sender, participants,
            row.body(), row.createdAt()));
    return Sent.created(row);
}
```

Validate every request before deduplication. Keep the final checks, insert, read update and event
in the same transaction. For the GROUP fixture, `activeInOrganization` filters the ordered IDs
using `directory.activeMembers` in batches of at most 1,000. Preserve order and require the sender.
Propagate lookup failures. The same code serves group sends in milestone 14 (§8.3).

```sql
-- 5.4 (Q4). Times never go backwards within one conversation.
update chat.conversation
   set last_seq = last_seq + 1,
       last_message_at = greatest(clock_timestamp(), coalesce(last_message_at, created_at))
 where id = :id and org_id = :org and status = 'ACTIVE'
returning last_seq, last_message_at;

-- 5.5
insert into chat.message (conversation_id, seq, id, org_id, kind, sender_id, client_msg_id, body, version, created_at)
values (:id, :seq, :messageId, :org, 'USER', :sender, :clientMessageId, :body, 1, :lastMessageAt);

-- 5.6. Read state never moves backwards.
update chat.conversation_member set last_read_seq = greatest(last_read_seq, :seq)
 where conversation_id = :id and org_id = :org and user_id = :sender and status = 'ACTIVE';
```

`members.activeIds` uses `ORDER BY user_id` in PostgreSQL for both events. Preserve the list
with `List.copyOf`. In milestone 11 no production listener subscribes to either event.

### Step 4.4 — Tests

`SendMessageIT` (`@AccessWebTest`, two users, DM through the API):

| Test | Checks |
| --- | --- |
| `CHT-03: a participant sends a message` | 201 with `id`, `seq` 1, `createdAt` and the other fields. Row: USER, version 1. `created_at` equals `last_message_at`. `last_seq` 1. Sender's `last_read_seq` 1, the other's 0. |
| `CHT-11: read state stays private` | After a send, both callers GET the DM and reopen it. Each sees only their own `lastReadSeq`. Send, retry and history responses contain no read positions. |
| `CHT-03: 10,000 code points are accepted, including emoji and right-to-left text` | 10,000 supplementary code points (40,000 bytes) pass. 10,001 give 400 `SIZE` on `text`. |
| `CHT-03: blank text is refused` | Missing, empty or `isBlank()` after normalization gives 400 `NOT_BLANK`. U+00A0 or U+200B alone passes. Test oversized escaped JSON separately for 413. |
| `CHT-04: the text is stored as sent` | Leading and trailing spaces, indentation, tabs, Markdown, U+2028 and emoji joiners stay. CRLF becomes LF. Controls go (TRD 12.7, Q17 b). |
| Validation | Missing or malformed `clientMessageId`: `NOT_NULL` or `INVALID_FORMAT`. No text value in any error body. |
| `CHT-07: the same clientMessageId returns the stored message` | 200, same body. One row. `last_seq` unchanged. With different text the stored text comes back (Q15). |
| `CHT-07: the same clientMessageId in another conversation is a new message` | 201 in both. |
| `CHT-12: a new message to a removed member gets 409 PARTICIPANT_NOT_ACTIVE` | Other person REMOVED, then LEFT: 409, no row, `last_seq` unchanged, no event. |
| `CHT-12: a stored message is still returned after the other person left` | Send, remove the other person, retry: 200 with the stored message. |
| `NFR-10: a non-participant gets the same 404 as for a missing conversation` | Active Member and Owner outside the DM; foreign conversation ID. No row. |
| Organization exit | `403 NOT_A_MEMBER` before any Chat lookup. |

`SendConcurrencyIT`:

| Test | Checks |
| --- | --- |
| `CHT-06: 50 parallel sends get sequence numbers 1 to 50` | `ConversationRowLock` holds the row. Submit 25 sends from each participant with distinct IDs. Wait until `LockWaits` reports six (F9). Release. All 201. The `seq` values are exactly 1…50. 50 rows, `last_seq` 50. `created_at` never decreases with `seq` (Q4). Each sender's `last_read_seq` is their highest `seq`. |
| `CHT-07: ten parallel sends with one clientMessageId store one message` | One 201, nine 200, one `id` and `seq`, one row, `last_seq` + 1. |
| Conversation lock first | Hold the conversation row. While the send waits, commit a sender or peer exit. Release the row and verify the outcomes below. |
| Exit wins the organization lock | Pause removal or leave before commit. Let the send pass the interceptor and wait for the shared lock. Commit the exit and check the outcomes below. Repeat with exit rollback and expect a new send to succeed once. |
| Send wins the organization lock | Pause the send after its final membership check. Complete a send in another DM in that organization. Then start the exit and confirm it waits. Commit the first send and require one message and event for that DM. Repeat with send rollback and require neither. In both runs the waiting exit completes. |
| Group cleanup pending | With a SQL group fixture, end one organization membership only. The exited sender gets 403. Another member can send and the event excludes the exited user. |
| Rollback | Fail after allocation. No row, read change or committed event. The next send reuses the uncommitted sequence. |
| `CHT-06: repeated races without the lock fixture` | Five rounds of 20 sends started at a barrier. No gap, no duplicate. |

Run both orders for sender and peer, for admin removal and voluntary leave. Use separate
connections, test-only barriers and bounded checks of database lock waits (`LockWaits` or
`pg_blocking_pids`). Exercise the real membership writers. Assert committed state with a fresh
connection and record events after commit. Avoid sleeps and HTTP completion order as evidence.

After a committed exit a former sender gets `403 NOT_A_MEMBER` even on retry. An active sender
gets `409 PARTICIPANT_NOT_ACTIVE` for new DM messages to the exited peer and 200 for a stored
retry. Compare message rows, sequence, activity time, read positions and `MessagePosted` counts
before and after each rejection or replay. All stay unchanged.

`SendRetryAccessIT` (**Q11**):

| Test | Checks |
| --- | --- |
| `TRD 12.3: a retry after the sender lost participation returns 404, not the stored message` | Owner SQL creates a GROUP with both users. Send through the API: 201. Owner SQL ends the sender’s row with `ended_at`, `REMOVED_BY_CREATOR` and the other user as `ended_by`, and sets `member_count = 1`. The identical retry gets 404 `CONVERSATION_NOT_FOUND`, the same as a random ID, without `Idempotent-Replayed` or any message value. Rows unchanged. |
| `TRD 12.3: a retry after the group closed returns 404` | In a separate fixture end both rows as LEFT with each user as their own actor. Set CLOSED, `member_count = 0` and `closed_at` in one update. Repeat the 404 and unchanged-state checks. |
| `TRD 12.3: a retry after leaving the organization returns 403 NOT_A_MEMBER` | Same checks with 403. |

`ChatEventsModuleIT`: a send publishes one `MessagePosted` with both participants, `seq`, version 1, the body and
`createdAt`. A stored retry, a 409 and a 404 publish nothing.

`ChatLogPrivacyIT` (pattern of `LogPrivacyIT`): send a canary text, a stored retry and a 400 at production INFO and
local DEBUG. The canary never appears in the output (NFR-11, TRD 15.1).

### Step 4.5 — Isolation

- `TenantWorld`: Ahmed sends a canary message in the Acme DM. The text joins the markers.
- Olivia sends a canary in her DM with Ines (`hiddenValues`). Inside the replay test only, invite
  Mehmet to Initech Lab and accept through HTTP. Have him open a DM with Olivia and send. Olivia
  removes him from Initech Lab. Take a new snapshot and retry with the same `clientMessageId`.
  Expect `403 NOT_A_MEMBER` (F10, **Q11 b**). Keep the suites sequential. Before and after this
  test Mehmet’s only active membership is Globex, so the profile checks work in either suite order.

```java
tenant("POST /v1/orgs/{orgId}/conversations/{id}/messages")
        .resource("id", A_CONVERSATION)
        .body(Map.of("clientMessageId", "0193a2c4-9999-7000-8000-0123456789ab", "text", "Intruder")),
new ById("POST /v1/orgs/{orgId}/conversations/{id}/messages", Set.of(Kind.DIRECT),
        Map.of("clientMessageId", "0193a2c4-9999-7000-8000-0123456789ab", "text", "Intruder")),
```

Proof:

```bash
make openapi
make it T=SendMessageIT && make it T=SendConcurrencyIT && make it T=SendRetryAccessIT
make it T=ChatEventsModuleIT && make it T=ChatLogPrivacyIT && make it T=IsolationSuitesIT
```

---

## PR 5 — History with `beforeSeq` and `afterSeq` (CHT-08, CHT-09)

### Step 5.1 — Parameters and response (Q7)

```java
record HistoryQuery(
        @Nullable @Min(1) Long beforeSeq,
        @Nullable @Min(0) Long afterSeq,
        @Nullable @Min(1) @Max(100) @Schema(defaultValue = "50") Integer limit) {}

record MessagePageResponse(List<MessageResponse> items, boolean hasMore) {}
```

```java
@RequiresPermission(Permission.CHAT_USE)
@GetMapping("/v1/orgs/{orgId}/conversations/{id}/messages")
MessagePageResponse history(CurrentUser me, @PathVariable UUID orgId,
        @Parameter(schema = @Schema(type = "string", format = "uuid")) @PathVariable String id,
        @ParameterObject @Valid HistoryQuery query) { … }
```

### Step 5.2 — `MessageHistory`

```java
@Transactional(readOnly = true)
public MessagePage page(OrgId org, UserId caller, ConversationId id, HistoryRange range) {
    scope.enter(org);
    var rows = Visibility.orNotFound(
            messages.visibleRange(org, id, caller, range, range.limit() + 1),
            ChatErrorCode.CONVERSATION_NOT_FOUND);
    return MessagePage.of(rows, range.limit());
}
```

Read access and messages in one statement. Select the ACTIVE conversation joined to the caller’s
ACTIVE row by organization and conversation ID. Use `LEFT JOIN LATERAL` for the scoped range below.
No outer row means hidden. A visible row with a null message means an empty page. Preserve the same
sequence order in the outer query. Return at most `limit` messages and set `hasMore` from the extra row.
Reading a page never marks it read.

| Request | SQL (primary key range scan) | Order |
| --- | --- | --- |
| no parameter | `where conversation_id = :id and org_id = :org order by seq desc limit :n` | new to old |
| `beforeSeq` | `… and seq < :before order by seq desc limit :n` | new to old |
| `afterSeq` | `… and seq > :after order by seq asc limit :n` | old to new |
| both (Q7 a) | `… and seq > :after and seq < :before order by seq asc limit :n` | old to new |

### Step 5.3 — Tests

`MessageHistoryIT` (messages through the API for small cases, `ChatRows` for 120 messages):

| Test | Checks |
| --- | --- |
| `CHT-08: the first page has the newest messages from new to old` | Default 50, `hasMore` true. |
| `CHT-08: beforeSeq pages back to the first message` | Walk with the last `seq` until `hasMore` is false. Every `seq` once, no gap. |
| `CHT-09: afterSeq returns the messages after a sequence number` | Old to new. Beyond `lastSeq`: empty, `hasMore` false. |
| `CHT-09: afterSeq and beforeSeq fill one gap` | Walk forward by the last returned `seq` with fixed upper bound. Reversed or adjacent bounds give an empty page. An upper bound above `lastSeq` still includes matching rows. |
| Validation | `limit` 0 and 101, `beforeSeq` 0, `afterSeq` −1, a non-number: 400 on the parameter (`MIN`, `MAX`, `INVALID_FORMAT`). Empty DM: `{"items":[],"hasMore":false}`. |
| `CHT-12: the remaining participant reads the DM after the other person left` | 200 with all messages. |
| `NFR-10: non-participants get the same 404 as for a missing conversation` | Active Member, Owner, ended group row (owner SQL), foreign conversation. Former organization member: 403. |

Isolation:

```java
tenant("GET /v1/orgs/{orgId}/conversations/{id}/messages").resource("id", A_CONVERSATION),
new ById("GET /v1/orgs/{orgId}/conversations/{id}/messages", Set.of(Kind.DIRECT), null),
```

Proof:

```bash
make openapi
make it T=MessageHistoryIT && make it T=IsolationSuitesIT
```

---

## PR 6 — F3 over REST, seed and request collection

### Step 6.1 — `DirectMessageFlowIT`

Real dev-realm tokens, isolated PostgreSQL and the mail recorder, like `InvitationFlowIT`. Olivia creates an
organization and invites Mehmet and Ines through the API.

| Test | Checks |
| --- | --- |
| `F3 step 1: Mehmet finds Ines` | `GET …/members?status=ACTIVE` contains Ines (member search in milestone 17, **Q16 c**). |
| `F3 step 2: Mehmet opens a DM with Ines; Lalo creates it or returns the existing one` | 201, then 200 for Mehmet and for Ines with the same `id`. |
| `F3 step 3: Mehmet sends "Welcome to the team!"` | 201. |
| `F3 step 4: Lalo saves the message with the next sequence number` | Both read `seq` 1 with the exact text. A second message gets `seq` 2. |

### Step 6.2 — `make seed` (Q16)

`dev/seed/seed.sh` gains `ensure_dm` after the Acme members:

```bash
ensure_dm mehmet@acme.test ines@acme.test welcome   # starts with "Welcome to the team!" (F3)
ensure_dm olivia@acme.test ahmed@acme.test planning
ensure_dm sara@acme.test   ines@acme.test  review
```

- `ensure_dm` gets both tokens and user IDs from `/v1/me`, then calls `POST …/conversations/direct`. 201 prints
  "created". 200 means the DM exists.
- Read the newest message (`GET …/messages?limit=1`). If it matches the last seed sender and ID, report
  “nothing to do”. If later messages exist, page back to check for that pair. Write the set in order,
  alternating senders, only if incomplete. Stop at the first failure so the last line signals completion.
- Each line has a fixed `clientMessageId`: SHA-256 of `lalo-seed:<org>:<set>:<line>` (`shasum -a 256` or
  `sha256sum`) formatted as a version 8 UUID. A partly finished run can run again: stored lines return 200.
- It never prints tokens, links or message text.

### Step 6.3 — `dev/http/direct-messages.http`

```http
### F3 step 1. Member search arrives in milestone 17. Use the member list and copy Ines's userId to inesId.
GET {{baseUrl}}/v1/orgs/{{orgId}}/members?status=ACTIVE
Authorization: Bearer {{token}}

### F3 step 2. Open the DM: 201 the first time, then 200. Copy id to conversationId.
POST {{baseUrl}}/v1/orgs/{{orgId}}/conversations/direct
Authorization: Bearer {{token}}
Content-Type: application/json

{"userId":"{{inesId}}"}

### F3 step 3. Send. Run it twice: the second answer is 200 with the same id and seq.
POST {{baseUrl}}/v1/orgs/{{orgId}}/conversations/{{conversationId}}/messages
Authorization: Bearer {{token}}
Content-Type: application/json

{"clientMessageId":"{{clientMessageId}}","text":"Welcome to the team!"}

### F3 step 4. Ines reads the history, new to old. Use make token USER=ines as inviteeToken.
GET {{baseUrl}}/v1/orgs/{{orgId}}/conversations/{{conversationId}}/messages?limit=20
Authorization: Bearer {{inviteeToken}}

### Gap fill after seq 0 (CHT-09)
GET {{baseUrl}}/v1/orgs/{{orgId}}/conversations/{{conversationId}}/messages?afterSeq=0
Authorization: Bearer {{inviteeToken}}

### One conversation
GET {{baseUrl}}/v1/orgs/{{orgId}}/conversations/{{conversationId}}
Authorization: Bearer {{token}}
```

`http-client.env.json` gains `inesId`, `conversationId` and a fixed `clientMessageId`.

Proof:

```bash
make it T=DirectMessageFlowIT
make up && make run          # in another shell
make seed && make seed       # second run prints "nothing to do" for both organizations and all three DMs
```

---

## PR 7 — Handoff, documents and acceptance

### Step 7.1 — Platform handoff

New section "Chat storage (milestone 11)":

| Setting | Value | Scope |
| --- | --- | --- |
| Database | Apply V12–V14 as `lalo_owner`. `lalo_app` gets SELECT, INSERT and UPDATE on the three parent tables only. No partition, DELETE or TRUNCATE privileges. | All environments |
| Row-level security | Enabled, not forced, on the three parents and all 16 partitions. `lalo_app` never owns them and has no `BYPASSRLS`. Check flags, policies and grants after each restore (P5). | All environments |
| Connection pooler | If a pooler such as the CloudNativePG PgBouncer sits in front of PostgreSQL, use session or transaction pooling. Statement pooling breaks the transaction-scoped `lalo.org_id`. | All environments |
| Operator reads | Use `BEGIN`, `SET LOCAL lalo.org_id`, the scoped query and `COMMIT` as `lalo_app`. Do not use the owner role for routine reads. | All environments |
| Partitions | `chat.message` has a fixed 16 hash partitions. A different count needs a migration plan (ADR-004 review). | All environments |

### Step 7.2 — Documents

- AGENTS.md Chat section final text. Development guide: milestone 11 status and links to the reports.
- TRD §14.9 and §14.14 already explain `SET LOCAL lalo.org_id`. Check both against the final commands.
- `make docs`: compare the Chat components with the C4 model (Conversation Service, Message Service).
- README: nothing new unless `make help` changes.

### Step 7.3 — Acceptance and reports

Run the [final acceptance check](#final-acceptance-check) and write one report per PR below.

---

## Final acceptance check

**Data loss warning.** `make reset` deletes local volumes. Use a disposable Compose project with its own ports, as in
milestones 7 to 10, if your local data matters.

```bash
make format && git status --short          # no changes
DOCKER_HOST=tcp://127.0.0.1:9 make test    # unit, architecture and catalog tests
make verify                                # all tests; under 15 minutes (QA-13)
make isolation                             # tenant and conversation suites with the Chat cases
make reset && make up && make run          # WARNING: deletes all local data
# In another shell:
make seed && make seed                     # the second run prints "nothing to do"
MEHMET=$(make -s token USER=mehmet); INES=$(make -s token USER=ines); AHMED=$(make -s token USER=ahmed)
GUS=$(make -s token USER=gus@globex.test)
ACME=$(curl -s -H "Authorization: Bearer $MEHMET" localhost:8080/v1/orgs | jq -r '.items[] | select(.slug=="acme-design") | .id')
INES_ID=$(curl -s -H "Authorization: Bearer $INES" localhost:8080/v1/me | jq -r .userId)
DM=$(curl -s -X POST -H "Authorization: Bearer $MEHMET" -H 'Content-Type: application/json' \
  -d "{\"userId\":\"$INES_ID\"}" "localhost:8080/v1/orgs/$ACME/conversations/direct" | jq -r .id)
CMID=$(uuidgen)
for i in 1 2; do curl -s -o /dev/null -w '%{http_code}\n' -X POST -H "Authorization: Bearer $MEHMET" \
  -H 'Content-Type: application/json' -d "{\"clientMessageId\":\"$CMID\",\"text\":\"Welcome to the team!\"}" \
  "localhost:8080/v1/orgs/$ACME/conversations/$DM/messages"; done                # 201, then 200
curl -s -H "Authorization: Bearer $INES" "localhost:8080/v1/orgs/$ACME/conversations/$DM/messages?limit=1" \
  | jq -c '.items[0] | {seq, text}'                                                # the new message
curl -s -H "Authorization: Bearer $AHMED" "localhost:8080/v1/orgs/$ACME/conversations/$DM" | jq -c '{status, code}'
# {"status":404,"code":"CONVERSATION_NOT_FOUND"}
curl -s -H "Authorization: Bearer $GUS" "localhost:8080/v1/orgs/$ACME/conversations/$DM" | jq -c '{status, code}'
# {"status":404,"code":"ORGANIZATION_NOT_FOUND"}
docker compose exec postgres psql postgresql://lalo_app:local-app@localhost/lalo -Atc "select count(*) from chat.message"
# 0 (no scope)
docker compose exec postgres psql postgresql://lalo_app:local-app@localhost/lalo -qAt \
  -c "begin; set local lalo.org_id = '$ACME'; select count(*) from chat.message; commit;"           # the seeded count plus one
docker compose exec postgres psql -U postgres -d lalo \
  -c "select count(*) from modulith.event_publication where completion_date is null"   # 0
```

## Deliverable → test

| Deliverable | Test |
| --- | --- |
| Three tables, 16 partitions, every CHECK and index of TRD 7.2 and 7.3 | `ChatSchemaIT` |
| A comment on every object, including policies and partitions | `SchemaCommentsIT` |
| RLS with the TRD 7.4 policy; deny by default | `ChatRowLevelSecurityIT`, `ChatSchemaIT` |
| Grants for `lalo_app` only; `lalo_app` is not the owner | `ChatSchemaIT` |
| `OrgScope` at the start of every chat transaction | `OrgScopeIT`; every Chat IT runs as `lalo_app` with RLS |
| F3 steps 1–4 over REST | `DirectMessageFlowIT`; `dev/http/direct-messages.http`; final acceptance check |
| One DM per pair (also in parallel) | `DirectConversationIT`, `ChatSchemaIT` |
| Send as TRD 8.3, `MessagePosted` with `participantIds` | `SendMessageIT`, `ChatEventsModuleIT` |
| Organization exit and sends commit in lock order | `MemberDirectoryIT`, `SendConcurrencyIT`, `DirectConversationIT` |
| 50 parallel sends get 1…50 | `SendConcurrencyIT` |
| Repeated `clientMessageId`, also in parallel, stores one message | `SendMessageIT`, `SendConcurrencyIT` |
| Retry after lost participation gives 404, organization exit gives 403 | `SendRetryAccessIT` and `IsolationSuitesIT` (Q11) |
| `PARTICIPANT_NOT_ACTIVE` (CHT-12) | `SendMessageIT`, `SendConcurrencyIT` |
| History with `beforeSeq` and `afterSeq`; one conversation | `MessageHistoryIT`, `DirectConversationIT` |
| Production Chat error codes | `ErrorCodeCatalogTests`, the ITs above |
| `ConversationAccess` | `ConversationAccessIT`, `ModularityTests` |
| Isolation cases for the new endpoints | `TenantIsolationCatalogTests`, `IsolationSuitesIT` |
| `make seed` with DMs and messages | PR 6 proof, final acceptance check |

## Requirement → test

| Requirement | Tests (name or display name contains the ID) |
| --- | --- |
| CHT-01 | `DirectConversationIT`, `ChatSchemaIT`, `DirectMessageFlowIT` |
| CHT-02 | `DirectConversationIT`, `IsolationSuitesIT` (body resource, Q12 c) |
| CHT-03, CHT-04 | `SendMessageIT`, `SendMessageRequestTests` |
| CHT-05 | Milestone 13. Here `ChatEventsModuleIT` checks `participantIds`. |
| CHT-06 | `SendConcurrencyIT` |
| CHT-07 | `SendMessageIT`, `SendConcurrencyIT`, `ChatSchemaIT` |
| CHT-08, CHT-09 | `MessageHistoryIT` |
| CHT-11 (privacy only) | `SendMessageIT`. Marking read and device sync follow in 12–13. |
| GRP-24 (schema only) | `ChatSchemaIT`. Closure follows in 14 and purge in 20. |
| CHT-12 | `SendMessageIT`, `MessageHistoryIT`, `DirectConversationIT`, `SendConcurrencyIT` |
| NFR-10 | `IsolationSuitesIT`, `ChatRowLevelSecurityIT`, `SendRetryAccessIT`, the NFR-10 tests in each Chat IT |
| NFR-11 | `ChatLogPrivacyIT`, `ChatEventsTests` |
| F3 steps 1–4 | `DirectMessageFlowIT` |

## Checks pending at planning time

- **PostgreSQL 18, checked in PR 1.** F1–F6 passed on PostgreSQL 18.7. The V6 comment loops cover
  the inherited constraints, including named `NOT NULL` constraints. See the [reports](#reports).
- **JDK 25, checked in PR 3.** `ChatEventsModuleIT` verified F7 with IDs starting with `8f` and `10`. PostgreSQL ordered the pair and event members.
- **Flyway, checked in PR 1.** V14 created all 16 partitions as `lalo_owner` in the migration.
- **Spring, checked in PR 2.** `OrgScopeIT` verified suspension, resumption and cleanup on commit
  and rollback with `TransactionTemplate` and PostgreSQL. See the [reports](#reports).
- **Validation, checked in PRs 4 and 5.** Malformed `clientMessageId` and `beforeSeq` values give
  `INVALID_FORMAT` on their own fields.
- **springdoc, checked in PRs 4 and 5.** The contract sets `maxLength` to 10,000 on `text`, lists each
  history bound as an optional `int64` query parameter and uses a distinct `MessagePageResponse` schema.
- **Modulith, checked in PR 3.** `@ApplicationModuleTest` for Chat starts Identity and Organizations as direct dependencies.
- **Hikari, checked in PR 4.** All 50 sends completed with six connections. The test confirmed six lock waits before releasing the conversation.
- **Isolation context, checked in PR 3.** A third organization with the six existing dev-realm users needs no realm change.
- **`make verify` time:** the new ITs add about one to two minutes to the 4 min 48 s of milestone 10.

---

## Design decisions

The questions and recommendations refer to the planning baseline, TRD 0.3.10. The **answers**
and [TRD 0.3.15](TRD-changelog.md#0315--2026-12-15) govern implementation.

**Q1 — Row-level security policy.** **TRD unclear.** The TRD 7.4 policy `org_id = current_setting('lalo.org_id')::uuid`
fails on a connection that never set the value (F1) and on a reused pooled connection after an earlier scoped
transaction (F2). TRD 7.4 wants "no rows" instead. Proposal:
(a) `USING` and `WITH CHECK` both `org_id = nullif(current_setting('lalo.org_id', true), '')::uuid`, one
`FOR ALL TO lalo_app` policy per table.
(b) `ENABLE` without `FORCE`, so `lalo_owner` (Flyway, test fixtures, restores) keeps owner access. `lalo_app` never
owns chat tables.
(c) Also enable RLS on each message partition, with no policy, so a later child grant still shows nothing.
(d) A malformed value fails the statement (fail closed).
(e) `COMMENT ON POLICY` for each policy, checked by `SchemaCommentsIT`.

Recommendation: (a)–(e), and change the TRD 7.4 policy text.

**Answer.** **Adopt (a)–(e).** Use `org_id = nullif(current_setting('lalo.org_id', true), '')::uuid`
for both clauses of one `FOR ALL TO lalo_app` policy per parent. Missing and empty settings must
hide rows and reject inserts. A malformed UUID fails on cast. Enable RLS without FORCE on all 19
tables. Keep children without grants or policies. Comment and test every policy (§§7.4–7.5).

**Q2 — How `OrgScope` works.** **Suggestion.** TRD 7.4 names the component but not how it is enforced. A forgotten
call returns empty results without an error (ADR-005 warns about this). Proposal:
(a) `OrgScope.enter(OrgId)` needs an active transaction. It runs `select set_config('lalo.org_id', ?, true)`, because
`SET LOCAL` cannot take a bind parameter, and binds the organization to the transaction. The same organization again
does nothing. Another organization fails. A nested `REQUIRES_NEW` starts without a scope.
(b) Every chat repository method calls `scope.require(org)` first and fails with `IllegalStateException` when the scope
is missing or different. Every statement also filters `org_id = :org`.
(c) Services call `enter` first in every transaction. Listeners from milestone 15 use the event's organization.
Alternative: an aspect that sets the scope for every `@Transactional` method with an `OrgId` parameter. Less code, but
hidden, and unclear for a method with two organizations.

Recommendation: (a)–(c).

**Answer.** **Use explicit scope (a)–(c).** Enter the authorized `OrgId` first in each transaction with
`set_config` and a transaction binding. Re-entry for the same ID is safe. Reject a switch, missing
transaction or missing synchronization. Unbind on suspend, commit and rollback. Start `REQUIRES_NEW`
unscoped and restore the outer scope on resume. Require the matching ID before every repository or
lock call and in SQL. Listeners enter the event’s scope for each transaction (§7.4).

**Q3 — Shape of the send transaction.** **Suggestion**. TRD 8.3
step 4 reads the DM's other participant in a separate org-scoped transaction and asks `MemberDirectory` before the write
transaction. Step 5.3 uses that answer.
- **A (TRD as written):** preflight transaction, directory call, write transaction.
- **B:** one write transaction: lock, participants, stored message, then, for a new DM message only,
  `MemberDirectory.isActiveMember` inside the transaction (one primary key read on the same connection), then the
  sequence number. A stored retry skips the peer check.

Both original options left a gap between the last check and commit. The revised design below closes it.

Recommendation: B, and update TRD 8.3 step 4.

**Answer.** **B with both locks held through commit or rollback.** In one READ COMMITTED
transaction lock the ACTIVE conversation first, then call `MemberDirectory.lockActiveOrganization`.
Its `FOR SHARE` conflicts with the existing §8.8 writer lock. If the send wins, the exit waits.
If the exit wins, a fresh `AccessPolicy.check` and participant checks see the result. Require
the sender before deduplication. Check the peer only for a new DM message. Keep sends in
different conversations concurrent and measure contention with membership writes (TR-07).
See [TRD §8.3](TRD-v3.md#83-send-a-message-dm-or-group).

**Q4 — Times under the lock.** **TRD unclear.** TRD 8.3 sets `last_message_at = now()`, the transaction start (F8).
After a lock wait, message 7 can get an earlier `createdAt` than message 6, and `last_message_at` can move backwards.
That breaks the newest-first list in milestone 12. Proposal: in the sequence `UPDATE` set
`last_message_at = greatest(clock_timestamp(), coalesce(last_message_at, created_at))` and store the returned value as
the message's `created_at`. Times then never decrease with `seq`, and `last_message_at` equals the newest message's
`createdAt`.

Recommendation: yes, and update TRD 8.3 step 5.4.

**Answer.** **Yes.** Allocate `seq` and `last_message_at` together under the lock using the proposed
`greatest` expression. Use the returned time for the message, response and event. Times can tie.
Only `seq` determines order. Apply this to system messages too (§8.3).

**Q5 — Send rate limit now or in milestone 12.** **TRD unclear** (the TRD and the guide differ). TRD 8.3 step 2 applies
`message-send`. The development guide puts it in milestone 12 with the 429 test. Adding it now means the 50-parallel
test must turn limits off.

Recommendation: follow the guide. Milestone 12 adds `@RateLimited("message-send")` and its test.

**Answer.** **Milestone 12.** Keep the configured policy. Attach `@RateLimited("message-send")` and
test 10/s, 300/min and `429` with `Retry-After` in 12. Count attempts including database retries.
Give only the concurrency test a higher test quota then. Keep production defaults unchanged (§9.6).

**Q6 — Status codes and response bodies.** **TRD unclear.** TRD 8.3 names only "201 with `id`, `seq` and `createdAt`"
and "return it with 200".
(a) `POST …/direct`: `201 Created` with `Location: /v1/orgs/{orgId}/conversations/{id}` for a new DM, `200` for an
existing one. The same body.
(b) `ConversationResponse` in milestone 11: `id`, `kind`, `createdAt`, `lastSeq`, `lastMessageAt` (null before the
first message), `lastReadSeq` (the caller's) and `otherUserId` (DM only). Milestone 12 adds `unreadCount`, the preview
and the other person's name or "Removed member". Milestone 14 adds the group fields. Alternative: add `unreadCount` now.
(c) `kind` is `DIRECT` or `GROUP` in upper case, like `role` and `status`. TRD 9.2 writes the list filter as
`?kind=direct`. Milestone 12 then accepts both cases, or the TRD changes to upper case.
(d) `POST …/messages`: `201` with the full message. An identical retry returns `200` with the same body. No `Location`,
because there is no single-message GET. No `Idempotent-Replayed`, because that header belongs to the Valkey cache.
(e) `MessageResponse`: `id`, `seq`, `kind` (USER now, SYSTEM from milestone 14), `senderId`, `clientMessageId`, `text`,
`version`, `createdAt`, `editedAt` and `deletedAt`. The last two stay null until milestone 12. `clientMessageId` lets the
sender's other devices match their pending copy after a reconnect.

Recommendation: (a)–(e), with `unreadCount` in milestone 12.

**Answer.** **Adopt (a)–(e) with uppercase kinds.** Use the exact field sets above. DM creation
returns 201 with `Location`, repeat and detail return 200. Sends return the full message with
201 or 200 and neither `Location` nor `Idempotent-Replayed`. Use DIRECT/GROUP and USER/SYSTEM
in REST and push, and uppercase only for the list filter. Add unread count, preview and peer label
in 12 and group fields in 14 (§§9.2–9.3, 10.2). Read state stays private to the caller (CHT-11).

**Q7 — History parameters and response.** **TRD unclear.**
(a) `beforeSeq` (at least 1), `afterSeq` (at least 0), `limit` 1–100 with default 50. No parameter: the newest
messages. Both together: the window `afterSeq < seq < beforeSeq`, for one gap (TRD 8.4 step 2). Alternative: reject
both together with 400.
(b) Order: new to old for `beforeSeq` and for no parameter (CHT-08), old to new for `afterSeq` (CHT-09). Alternative:
always old to new.
(c) Body `{"items": [...], "hasMore": true}`. The next request uses the last item's `seq`. TRD 9.1 says history uses
`beforeSeq` and `afterSeq`, not `cursor`, so a `CursorPage` with an always-null `nextCursor` would mislead.
(d) A sequence number beyond `lastSeq` gives an empty page, not an error. Bad values give `400 VALIDATION_FAILED` on the
parameter.

Recommendation: (a)–(d).

**Answer.** **Accept (a)–(c) and clarify (d).** Use exclusive bounds, `beforeSeq >= 1`, `afterSeq >= 0`
and `limit` 1–100, default 50. Descend unless `afterSeq` is present. For both bounds advance
`afterSeq` within the fixed window. Fetch one extra for `hasMore`. Return `items` and `hasMore`
only. An empty interval or `afterSeq >= lastSeq` gives an empty page. A high `beforeSeq` still
matches earlier messages. Invalid parameters give field-specific 400 errors (§9.2).

**Q8 — DM edge cases.** **PRD unclear.**
(a) The other user is not an active member (unknown ID, another organization, never joined, left or removed) and no DM
exists. All cases must look the same (CHT-02, NFR-10). Options: (i) `422 NOT_ACTIVE_MEMBERS` without a list (TRD 9.5
already has the code for groups; a DM has one ID, and TRD 9.4 forbids echoing rejected values); (ii)
`409 PARTICIPANT_NOT_ACTIVE`; (iii) a new `404` code for users.
(b) A DM exists and the other person is no longer active: return it with 200, so the remaining participant can read the
history (CHT-12). Sending then gives 409. Alternative: 409 here too.
(c) A DM with yourself. TRD 7.2 requires `user_low < user_high`, and CHT-16 (notes to self) is a Could. Options: (i)
`400 VALIDATION_FAILED` on `userId` with a new reason `SELF`; (ii) the answer of (a); (iii) build CHT-16 now and allow
`user_low = user_high`.
(d) `@NotIdempotent(reason = "Get or create. The unique pair index returns the same DM on every repeat.")`. A repeat
reads current state, so it needs no Valkey cache and no replay check.
(e) Check only the other user with `MemberDirectory`. The caller passed `CHAT_USE` at order 100.

Recommendation: (a) (i), (b) 200, (c) (i), (d) yes, (e) yes.

**Answer.** **Choose (a)(i), (b) 200, (c)(i), (d) and refine (e).** Recheck the caller’s
`CHAT_USE` under the shared organization lock. Only for a new pair check the peer through
the directory. Give every ineligible ID the same `422 NOT_ACTIVE_MEMBERS`
without IDs. Reject self with `400 VALIDATION_FAILED` on `userId`, reason `SELF`. Return an existing
visible DM even after peer exit. Only new sends then fail with 409. Use `@NotIdempotent` and the
unique pair index. Order IDs with SQL `least` and `greatest` on every lookup and insert (§9.2).

**Q9 — Titles of the Chat codes.** **TRD unclear** (TRD 9.5 has none).

| Code | Status | Title | Detail |
| --- | --- | --- | --- |
| `CONVERSATION_NOT_FOUND` | 404 | We could not find this conversation. | — |
| `PARTICIPANT_NOT_ACTIVE` | 409 | This person is no longer a member of this organization. | You can still read your messages. |
| `NOT_ACTIVE_MEMBERS` | 422 | Some people are not active members of this organization. | Only if Q8 a (i). |

The enum lives in `chat.internal.ChatErrorCode`. Milestone 14 adds the group codes.

Recommendation: these titles, added to TRD 9.5.

**Answer.** **Use all three titles as written** in `chat.internal.ChatErrorCode` (§9.5). Add
“You can still read your messages.” only to the 409. Omit detail and IDs on the 404 and 422.
Keep the reviewed 403 set unchanged.

**Q10 — Schema details beyond TRD 7.2.** **Suggestion** and **TRD unclear.**
(a) Composite foreign keys `(conversation_id, org_id) → conversation (id, org_id)` from members and messages, with
`UNIQUE (id, org_id)` on the conversation. A child row can then never name another organization (F6).
(b) `joined_seq` is `NOT NULL` and `0` for DM participants, because a DM has no join message. Alternative: nullable.
(c) `added_by` is NULL for DM rows, because nobody "adds" a DM participant. Alternative: the creator.
(d) Extra checks: a DM is always ACTIVE with `member_count = 2`; non-negative counts and sequence numbers; `seq` and
`version` at least 1; USER messages need `client_msg_id`; `char_length(body)` at most 10,000; SYSTEM messages are
never edited or deleted; ACTIVE members have no end data and ENDED members need `ended_at` and `end_reason`; LEFT needs
`ended_by = user_id`. Optional: REMOVED_BY_CREATOR needs a different `ended_by`, LEFT_ORGANIZATION has none.
(e) Grants: SELECT, INSERT and UPDATE on the three parents. Nothing on partitions. No DELETE until the closed-group
purge (TQ-05) or ORG-13 needs it.
(f) Names: `conversation_direct_pair_key`, `conversation_member_active_user_idx`, `conversation_member_creator_key`,
`message_conversation_id_id_key`, `message_client_msg_key`, partitions `chat.message_p00` to `message_p15`.

Recommendation: all, including the optional checks in (d).

**Answer.** **Adopt (a)–(f), including all actor checks and the proposed names.** Require the
composite foreign keys, both zero sequences and NULL `added_by` for DM rows. Enforce all listed
state, count, text and version checks. Explicitly require non-null actors for LEFT (self) and
REMOVED_BY_CREATOR (another user). Require NULL for LEFT_ORGANIZATION. Grant SELECT, INSERT and
UPDATE only on the parents in milestone 11. Under GRP-24, include `closed_at` and
`conversation_closed_at_idx` in V12. Only a CLOSED group with zero members has a closing time.
Milestone 14 records closure. Milestone 20 grants DELETE on the parents for the 30-day purge (§§7.2–7.6).

**Q11 — How to prove "a retry after lost access returns 404".** **TRD unclear.** In milestone 11 nobody can lose
access to a DM while staying in the organization (F10). Proposal:
(a) `SendRetryAccessIT` creates a GROUP and its member rows with owner SQL (the schema allows it; there is no group API
yet). It sends through the API, ends the sender's row with owner SQL and retries: `404 CONVERSATION_NOT_FOUND`, the same
as a missing conversation, with no stored data and no change.
(b) The isolation suite's real replay in milestone 11 uses organization exit and expects `403 NOT_A_MEMBER`. Its world
is built only through the API (m10 Q3 c).
(c) Milestone 14 adds the replay with 404 through the public group API.

Recommendation: (a)–(c).

**Answer.** **Adopt (a)–(c).** Keep owner SQL for the separate group fixture in `SendRetryAccessIT`.
Send and retry over HTTP. Loss of participation or closure gives the same 404 as a missing ID.
In the real-token suite remove the sender from the organization for 403. Compare against state
after revocation. Prove the 404 through the public group API in 14 (§12.4).

**Q12 — Isolation world and engine.** **Suggestion.**
(a) `TenantWorld`: Ahmed opens a DM with Ines in Acme and sends a canary message. Gus opens a DM with Ahmed in Globex.
Ahmed belongs to both organizations and participates in the Acme DM, so P5 proves that participation never makes the
wrong organization path work. New resource `A_CONVERSATION` with `CONVERSATION_NOT_FOUND`.
(b) `StateDigest` also reads the three chat tables.
(c) Body resources (`Tenant.bodyResource("/userId", …)`), so P4 and P5 also cover CHT-02: Gus and Ahmed open a DM under
Globex with Ines (Acme only) and get the same answer as for a random ID (Q8 a). Without this, only
`DirectConversationIT` covers CHT-02.
(d) The conversation world uses a third organization, "Initech Lab <run>", built over HTTP with real tokens: Olivia
(Owner), Ines (Member), Ahmed (Owner and the never-joined outsider; TRD 12.4 asks for Owners) and Mehmet (for the
replay). The replay removes Mehmet from this organization only, so Acme and Globex never change.
(e) Four conversation entries: NoConversation for `POST …/direct`, ById with DIRECT for the other three.

Recommendation: (a)–(e).

**Answer.** **Adopt (a)–(e).** Use the two tenant DMs and the separate Initech Lab world above.
Join and remove Mehmet only within the replay test. Extend the snapshot to all Chat tables. Map `/userId` as a body resource, with a status and code,
and compare foreign and unknown users for both Owners. Exclude `clientMessageId` from resource
substitution. Add four tenant cases and four conversation cases (one `NoConversation`, three DIRECT
`ById`) with the operations (§12.4).

**Q13 — `ConversationAccess` contract.** **TRD unclear** (ADR-020 is still Proposed).
(a) `List<ConversationId> activeConversationIds(OrgId, UserId)`: ACTIVE conversations with an ACTIVE row for the user,
ordered by `last_message_at DESC NULLS LAST, id DESC`, at most `MAX_IDS = 10,000` (ADR-020 "newest first").
(b) `boolean isParticipant(OrgId, UserId, ConversationId)` with the same rule.
(c) Neither checks organization membership. Callers check `AccessPolicy` first, as Search does (TRD 8.9 step 2). A
former member's DM row stays ACTIVE (CHT-12).
(d) Each call runs in a read-only transaction with `OrgScope`. Inside a caller's transaction it requires the same
organization.
(e) Search adds the list-size metric in milestone 17.

Recommendation: (a)–(e).

**Answer.** **Adopt (a)–(e).** Authorize organization access before calling Chat. Require ACTIVE
conversation and participation in the same scope on every call. Return up to 10,000 IDs in
`last_message_at DESC NULLS LAST, id DESC` order. `isParticipant` checks the specified ID even
outside that cap. Start read-only or join a matching transaction. Search records the list size
in 17 (§6.4). ADR-020 remains proposed.

**Q14 — Events in milestone 11.** **Suggestion.**
(a) `MessagePosted` exactly as TRD 6.5, with `ConversationId`, `OrgId` and `UserId` as Organizations events do,
`participantIds` as a list in user ID order, and `toString()` without the body.
(b) Also define `ConversationCreated`, `ConversationKind`, `SystemMessage` and `SystemEventType` now, and publish
`ConversationCreated` (DIRECT, `name` and `systemMessage` null, both members) when a DM is created. The C4 model expects
it for Realtime. No listener exists yet, so no publication rows (TRD 6.5). Alternative: add `ConversationCreated` with
its listener in milestone 13.

Recommendation: (a) and (b).

**Answer.** **Define both now.** Use the §6.5 records and supporting types. Publish `ConversationCreated`
only for a newly inserted DM, with both members and null name and system message. Publish
`MessagePosted` only on a fresh insert. Copy the ordered participant list under the lock and
redact text and names. Expect no publication rows for these events until Realtime in 13 and
message indexing in 16 subscribe.

**Q15 — Same `clientMessageId` with different text.** **TRD unclear.** TRD 8.3 returns the stored message. Alternative:
`422 IDEMPOTENCY_KEY_REUSED` when the normalized text differs.

Recommendation: return the stored message with 200, as the TRD says. The client sees which text was stored.

**Answer.** **Return 200 with the current stored message.** Validate the request and current
access first. The first committed send wins for that conversation, sender and client UUID,
including when valid retry text differs. Never overwrite, restore deleted text, advance read
state or republish. `IDEMPOTENCY_KEY_REUSED` belongs to Valkey-backed operations (§§8.3, 9.1).

**Q16 — Seed and F3 step 1.** **TRD unclear.**
(a) Three DMs in Acme Design: Mehmet–Ines (starting with "Welcome to the team!"), Olivia–Ahmed and Sara–Ines, 40 short
simple English messages each (120). Milestone 14 adds "Release team" and the rest of "about 200" (TRD 14.8).
(b) Fixed `clientMessageId` values. A second run calls `POST …/direct` (200, no change) and reads the newest message once
per DM. TRD 14.8 says a second run makes "no Lalo write requests". This `POST` changes nothing. Change the wording to
"changes nothing"? Alternative: wait for the conversation list in milestone 12 and seed only then.
(c) F3 step 1 is member search (milestone 17). Until then the test, seed and `.http` file use the member list.

Recommendation: (a)–(c), and change the TRD 14.8 wording.

**Answer.** **Adopt (a)–(c).** Seed the three named Acme DMs and 120 lines with fixed IDs.
Allow a repeat open (200) and history reads. A completed rerun changes no sample data, sends
no mail and emits no Chat events. Use the active member list for F3 until 17. Milestone 14
adds “Release team” and brings the total to about 200 messages (§14.8).

**Q17 — Text rules.** **TRD unclear.**
(a) "Whitespace-only" means `String.isBlank()` after TRD 12.7 normalization, the rule that organization descriptions
already use. Text of only no-break spaces or zero-width characters is accepted.
(b) CHT-04 says the backend "does not change" the text. TRD 12.7 converts line ends, removes controls and applies NFC.
I read CHT-04 as "no rendering or Markdown processing" and follow the TRD.
(c) 10,000 code points fit the 65,536-byte body limit as plain UTF-8 (at most 40,000 bytes). A client that escapes every
character as `\uXXXX` (up to 12 bytes each) can exceed it. Document "send UTF-8 and do not escape non-ASCII" on the send
operation and keep the limit?

Recommendation: (a) yes, (b) yes, (c) yes.

**Answer.** **Yes to (a)–(c).** Apply `Text.multiLine` then reject null or `String.isBlank()`.
No-break and zero-width spaces alone pass. Preserve formatting and Markdown after line-ending,
control and NFC normalization. Count all 10,000 code points including spacing. Document direct
UTF-8 for non-ASCII text. Keep the 65,536-byte cap on the entire encoded body (§12.7).

**Q18 — `docs/adrs/ADR-019.md`.** The accepted file includes the decision but stops before the
consequences and review trigger (F15). Should PR 0 copy the missing text from TRD §19?

Recommendation: yes, as a documentation fix.

**Answer.** **Leave the accepted file intact.** The standalone record already has the full
decision and an acceptance date of 14 December 2026. Use [TRD §19](TRD-v3.md#adr-019-model-group-conversations-as-a-second-conversation-kind-in-the-chat-module)
for the consequences and review trigger. Correct the index and guide references without altering
the accepted ADR or its status.

---

## Reports

### PR 0 — Design decisions, 14 December 2026

Answered [Q1–Q18](#design-decisions) and aligned the implementation steps, AGENTS.md, the
development guide and [TRD 0.3.11](TRD-changelog.md#0311--2026-12-14). Checked the Flyway
sequence through V11, the existing directory and permission APIs, text normalization, isolation
fixtures and the ADR-019 decision. Documentation only. No application tests ran. PRs 1–7 still
need implementation, verification and clean local acceptance.

**15 December 2026 follow-up.** Applied [TRD 0.3.12](TRD-changelog.md#0312--2026-12-15)
to the planned V12 and the private read-state checks. [TRD 0.3.13](TRD-changelog.md#0313--2026-12-15)
records the index, fixture and acceptance details. The existing tenant suite expects Mehmet to have
one active organization, so his third-organization membership lasts only for the replay test.

**15 December 2026 concurrency follow-up.** [TRD 0.3.15](TRD-changelog.md#0315--2026-12-15)
revises Q3 and Q8. PR 2 adds the locking query, PR 3 uses it for DM opens and PR 4 must
prove both commit orders for sends and exits. These implementation checks remain pending.

### PR 1 — Chat schema, row-level security and grants, 15 December 2026

Flyway applied V12–V14 in order as `lalo_owner`. V12 includes the closing time and purge index
for GRP-24. V13 and V14 tie each member and message to its conversation and organization.
V14 creates `message_p00` through `message_p15` and copies the column, constraint and index
comments. `SchemaCommentsIT` now checks policies across all seven application schemas.

On PostgreSQL 18.7, `ChatSchemaIT` checked the constraints, DM and retry keys, hash bounds,
indexes, ownership and effective grants. All 19 tables have RLS enabled without FORCE.
Only the three parents grant `lalo_app` SELECT, INSERT and UPDATE. Each has one organization
policy. The partitions have no application grants or policies.

`ChatRowLevelSecurityIT` used plain JDBC as `lalo_app` with two organizations. Fresh connections
and connections reused after commit or rollback exposed no rows without a scope. A scope set
in autocommit expired after the statement. Foreign rows stayed hidden from reads, joins, locks
and updates. PostgreSQL rejected out-of-scope writes, malformed scopes and direct partition
reads. A repeated DM open returned no second row from `ON CONFLICT DO NOTHING RETURNING`.

**Verification on JDK 25 and PostgreSQL 18.7**

| Command | Result |
| --- | --- |
| `make it T=ChatSchemaIT,ChatRowLevelSecurityIT,SchemaCommentsIT` | 58 passed (51 schema, 6 RLS, 1 comments). Spotless passed. |
| `DOCKER_HOST=tcp://127.0.0.1:9 make test` | 342 passed, including architecture and module checks. |

Neither run had failures, errors or skips. PR 2 adds transaction-bound `OrgScope` and the
repository and locking tests. Full milestone verification and clean local acceptance remain in PR 7.

### PR 2 — Chat scope, locks and conversation access, 15 December 2026

`OrgScope` binds one organization to the Spring transaction and sets PostgreSQL’s
`lalo.org_id` for that transaction. The repository and locks reject missing or mismatched
scopes before querying. `OrgScopeIT` verified that a reused PostgreSQL connection starts
unscoped after commit and rollback. A `REQUIRES_NEW` transaction could enter another
organization and the outer scope returned on resume.

`ConversationLock` locks an ACTIVE conversation for update. `ChatWriteAccess` takes the
shared organization lock through `MemberDirectory` and then checks `CHAT_USE` again.
`MemberDirectoryIT` used `pg_blocking_pids` to show that a writer could lock a different
organization immediately, waited for the first reader to commit and then waited for
the second reader to roll back.

`ConversationAccess` checks current participation and conversation status in the requested
organization. Callers still check organization access first. Tests covered activity order,
ties, empty DMs, ended participation, closed groups and foreign IDs. With 10,001 conversations,
the oldest fell outside the 10,000-ID list and still passed the direct participation check.

The three Chat error codes and the event records are in place. Tests checked list copies,
required fields, sequence and version bounds, sender inclusion and redaction of names and text.
PR 3 adds DM open and detail and publishes `ConversationCreated`. PR 4 publishes `MessagePosted`.

**Verification on JDK 25 and PostgreSQL 18.7**

| Command | Result |
| --- | --- |
| `DOCKER_HOST=tcp://127.0.0.1:9 make test` | 346 passed, including events, error catalog, architecture and module checks. |
| `make it T=MemberDirectoryIT,OrgScopeIT,ConversationAccessIT` | 13 passed (4 directory, 5 scope, 4 access). Spotless passed. |

Both final runs had zero failures, errors or skips. Full verification and local acceptance remain in PR 7.

### PR 3 — Open a DM and read one conversation, 15 December 2026

`POST /v1/orgs/{orgId}/conversations/direct` creates the conversation and both active
members in one transaction. With 20 simultaneous requests split between the two people,
one returned 201 with `Location` and the other 19 returned 200. All returned the same ID.
The database held one DM and two members. Only the creator published `ConversationCreated`.
A waiting insert also succeeded when the first transaction rolled back.

The open takes the shared organization lock and checks `CHAT_USE` again. Tests used
`pg_blocking_pids` to confirm that an exit waited for the open to commit. When the exit
committed first, a caller who left received 403. A peer who left prevented creation
(422) and the existing DM remained available (200).

`GET /v1/orgs/{orgId}/conversations/{id}` returns only the caller’s read position.
A non-participant, including an Owner, sees the same 404 as for a missing conversation.
Both isolation catalogs cover both routes. The two Globex Owners tested foreign and
unknown `/userId` values against the same 422 response. A third organization tested
conversation access with real tokens. State checks now include all three Chat tables.

The isolation test servers allow unlimited requests per connection. Tomcat otherwise
added a connection-close header to request 100 during a pair of privacy checks.
The comparisons still check header names, problem fields and hidden data.

**Verification on JDK 25 and PostgreSQL 18.7**

| Command | Result |
| --- | --- |
| `make openapi` | Regenerated both operations. `oasdiff` found no breaking changes against the release baseline. |
| `DOCKER_HOST=tcp://127.0.0.1:9 make test` | 347 passed, including architecture, module boundaries and both offline catalogs. |
| `make it T=DirectConversationIT,ChatEventsModuleIT,IsolationSuitesIT,TenantIsolationNegativeIT,OpenApiContractIT` | 91 passed, including 10 DM tests, one event test, 75 isolation checks, four negative tests and contract drift. |
| `make it T=ConversationIsolationEngineIT` | Five conversation isolation self-tests passed. |

The final runs had zero failures, errors or skips. Spotless passed. PR 4 adds message sends.
Full verification and local acceptance remain in PR 7.

### PR 4 — Send a message, 15 December 2026

`POST /v1/orgs/{orgId}/conversations/{id}/messages` returns the full message with 201.
A valid retry with the same conversation, sender and `clientMessageId` returns the current
stored version with 200, even if the request text changed. Only a new send advances the
sequence, activity time and sender’s read position. Neither response exposes read positions.

The send locks the conversation, takes the shared organization lock and checks access again.
Tests covered removal and leave for both participants in both commit orders and on rollback.
A former sender received 403. A peer’s exit blocked new sends with 409 and left stored retries
available. Lost group participation and closed groups gave the same 404 as a missing conversation.
A group send excluded a former organization member while cleanup was pending.

With six connections waiting on the conversation lock, 50 sends received sequences 1–50.
Five more rounds of 20 sends had no gaps. Ten parallel retries produced one message and one
committed `MessagePosted`. A rollback left the sequence available for the next send.
The test recorder uses an in-memory after-commit callback. Registering it as a transactional
Modulith listener required a second connection during commit and exhausted the test pool.

The HTTP tests accepted 10,000 emoji in UTF-8, rejected 10,001 code points and returned 413
for an oversized escaped body. The log checks found no message text at production INFO or
local DEBUG. Both isolation catalogs cover sends. With real tokens, Mehmet’s retry after
removal from Initech Lab returned 403 and left Chat unchanged.

**Verification on JDK 25 and PostgreSQL 18.7**

| Command | Result |
| --- | --- |
| `make openapi` | Regenerated the send operation. `oasdiff` found no breaking changes against the release baseline. |
| `make it T=SendMessageIT,SendRetryAccessIT,ChatEventsModuleIT,ChatLogPrivacyIT,SendConcurrencyIT,DirectConversationIT,OpenApiContractIT,IsolationSuitesIT,ConversationIsolationEngineIT,TenantIsolationNegativeIT` | 139 passed, including 25 concurrency tests, 82 isolation checks and contract drift. |
| `DOCKER_HOST=tcp://127.0.0.1:9 make test` | 349 passed, including architecture, module boundaries and both offline catalogs. |

The final runs had zero failures, errors or skips. Spotless passed. PR 5 adds message history.
Full verification and local acceptance remain in PR 7.

### PR 5 — History with `beforeSeq` and `afterSeq`, 15 December 2026

`GET /v1/orgs/{orgId}/conversations/{id}/messages` returns `items` and `hasMore`.
The default page has up to 50 messages, newest first. `beforeSeq` pages back from an
exclusive upper bound. With `afterSeq`, results run oldest first. To fill a gap, advance
`afterSeq` to the last returned sequence and keep `beforeSeq` fixed.

One read-only, organization-scoped query checks the active conversation and caller's
active participation, then fetches up to `limit + 1` messages. A visible empty window
returns 200 with an empty list. A missing, foreign, closed or inaccessible conversation
returns 404. The remaining DM participant can still read after the peer leaves, and the
former organization member receives 403 on the next page.
Reading does not advance either read position.

`MessageHistoryIT` covered 120 messages without gaps or duplicates, both query
directions, bounded gap fill, empty and reversed windows, field-specific 400 errors,
read-state preservation and access loss. Both isolation catalogs cover the new GET.

**Verification on JDK 25 and PostgreSQL 18.7**

| Command | Result |
| --- | --- |
| `make openapi` | Regenerated the history operation. `oasdiff` found no breaking changes against the release baseline. |
| `make it T=MessageHistoryIT,IsolationSuitesIT,DirectConversationIT,SendMessageIT,SendRetryAccessIT,OpenApiContractIT` | 122 passed, including 15 history tests, 88 isolation checks and the contract drift check. Spotless passed. |
| `DOCKER_HOST=tcp://127.0.0.1:9 make test` | 349 passed, including architecture, module boundaries and both offline catalogs. |

The final runs had zero failures, errors or skips. Full verification and local acceptance
remain in PR 7.

### PR 6 — F3 over REST, seed and request collection, 15 December 2026

`DirectMessageFlowIT` uses real dev-realm tokens, an isolated PostgreSQL database and Mailpit.
Olivia invites Mehmet and Ines through the API. Mehmet finds Ines in the active member list.
The first open returns 201 and both participants reopen the same DM with 200. The first send
returns 201, its retry returns the same message with 200, and both participants read the exact
text at sequence 1. Ines replies at sequence 2 and Mehmet reads the messages newest first.

The request collection covers these four steps, gap fill and conversation detail. The seed
script adds three Acme Design DMs with 40 messages each. Stable UUIDs let an interrupted
run resume, and a completed run can find the last seed message even if newer messages exist.

| Command or check | Result |
| --- | --- |
| `make it T=DirectMessageFlowIT` | One passed with zero failures, errors or skips. |
| `make it T=DirectMessageFlowIT,InvitationFlowIT` | Both passed, including the invitation regression check. |
| `make up && make run` | Five services and the local backend started on separate loopback ports in a disposable Compose project. Flyway applied V1–V14. |
| `make seed && make seed` | First run created both organizations and all three DMs. Second run reported “nothing to do” for both organizations and all three DMs. |
| PostgreSQL after both runs | Each DM had 40 messages at sequences 1–40, two senders and 40 distinct client message IDs. Four invitation sends and zero incomplete event publications remained. |
| Seed after 101 newer messages in the welcome DM | The script found its completion marker on an older page and skipped all three DMs. Counts were 40, 40 and 141. |

### PR 7 — Handoff, documents and acceptance, 15 December 2026

The platform handoff calls for V12–V14 to run as `lalo_owner` and grants `lalo_app`
SELECT, INSERT and UPDATE on the three Chat parents only. P5 checks ownership, privileges
and RLS after each restore. Use session or transaction pooling so `SET LOCAL lalo.org_id`
reaches the scoped query in the same transaction. Use `lalo_app` for routine reads.
Keep the 16 hash partitions unless an ADR-004 review and migration plan approve a change.
See the [local platform handoff](platform-handoff.md#chat-storage-milestone-11).

The local agent instructions link the F3 test and request collection and give the expected
seed counts. The local development guide links both implementation and acceptance reports.
See the [agent instructions](../AGENTS.md#chat-and-direct-messages) and
[development guide](Lalo_backend_Phase_1_development_guide_v2.md#milestone-11-chat-storage-and-direct-messages-over-rest).

`make docs` generated the Chat module diagram and canvas. The canvas lists `ConversationAccess`
through `JdbcConversationAccess` and dependencies on `MemberDirectory`, `AccessPolicy` and `UuidV7`.
The [local C4 model](lalo-workspace-v3.dsl) groups DM open and detail under Conversation Service
and send and history under Message Service. In code these map to `DirectConversationService`,
`MessageService` and `MessageHistory`. The C4 model also shows the permission rechecks after
the organization lock. Verified the `SET LOCAL` guidance in [TRD §14.9](TRD-v3.md#149-calling-the-api-locally)
and [§14.14](TRD-v3.md#1414-troubleshooting) with the scoped and unscoped queries below.

| Command or check | Result |
| --- | --- |
| `make format && git status --short` before documentation edits | Spotless succeeded. The working tree was clean. |
| `DOCKER_HOST=tcp://127.0.0.1:9 make test` | 349 passed with zero failures, errors or skips. |
| `make docs` | 1 passed with zero failures, errors or skips. Generated the module diagrams and canvases. |
| `make verify` | 349 unit and 816 integration tests passed with zero failures, errors or skips. Both smoke token modes passed. OpenAPI matched the live contract and oasdiff found no breaking changes. Wall time was 5 min 27 s, below the 15-minute QA-13 limit. |
| `make isolation` | 7 unit and 97 integration checks passed with zero failures, errors or skips. The report check found fresh results for both suites, both catalog classes and both negative test classes. |
| `make reset && make up && make run` | Used fresh volumes in disposable project `lalom11proof20261215`. Five services and the local backend started. Flyway applied V1–V14. |
| `make seed && make seed` | Both organizations and all three DMs reported “nothing to do” on the second run. |
| Send, retry and read with dev-realm tokens | Mehmet received 201 then 200 for the same message ID. Ines read the same text and sequence 41. |
| Read with Ahmed’s token | `404 CONVERSATION_NOT_FOUND`. |
| Read with Gus’s token | `404 ORGANIZATION_NOT_FOUND`. |
| PostgreSQL as `lalo_app` | 0 unscoped messages. 121 messages with Acme scope, split into DMs of 40, 40 and 41 messages. |
| Chat grants and policies | All 19 tables belonged to `lalo_owner` and had RLS enabled without FORCE. Three parent policies covered `lalo_app`, which had SELECT, INSERT and UPDATE on the parents, no DELETE or TRUNCATE, and no BYPASSRLS. |
| Incomplete Modulith publications | 0. |

The disposable project used distinct loopback ports for the backend and Compose services.
Its volumes were removed after the proof and pre-existing containers stayed running.
Token requests used the remapped Keycloak endpoint with the same grant and client as `make token`.
The handoff, agent instructions, development guide and C4 model follow the repository’s local
document convention. This report is the committed record of the changes and proof.
