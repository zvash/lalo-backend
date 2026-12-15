# Milestone 12 — Conversation list, read state, edit and delete: PR plan

**Milestone 12 complete · PRs 0–7 complete.** Local acceptance passed. See [Reports](#reports).

Planning baseline: AGENTS.md; TRD-v3 0.3.15 §6.4 (Chat, MemberDirectory, ConversationAccess), §6.5
(MessageEdited, MessageDeleted, ConversationRead, delivery and retries), §7.2, §7.3, §7.4, §7.6, §8.3, §8.4, §8.8,
§9.1 (pagination), §9.2, §9.4, §9.5, §9.6, §10.2, §12.3, §12.4, §12.7, §12.8, §14.8, §17; PRD-v3 CHT-10, CHT-11,
CHT-13, CHT-14, CHT-15, CHT-21, ORG-09, §8, §8.1, flows F3 and F7, Q5; development guide v2 (milestone 12 and
"Rules for every milestone"); `docs/m11_prs.md` (design decisions Q5, Q6, Q12 and the reports); `docs/m4_prs.md`
(structure); `docs/platform-handoff.md`; the C4 model (Chat components); current code on `main` at `e2c2977`
(PR #45, `m11/pr07`).

The baseline, questions and recommendations describe the original proposals. The recorded answers
and revised steps govern implementation. The checks at the end belong to the implementation PRs.

## Deliverable

From your request and the development guide:

- **Conversation list.** `GET /v1/orgs/{orgId}/conversations` with `cursor` and `limit` (TRD 9.1), newest
  `last_message_at` first, a preview of the last message, `unreadCount` (`lastSeq − lastReadSeq`), the other person
  of a DM and an optional `kind` filter, `DIRECT` or `GROUP` (CHT-10, **Q1–Q5**).
- **Read state.** `PUT /v1/orgs/{orgId}/conversations/{id}/read` moves the caller's `lastReadSeq` forward only and
  publishes `ConversationRead` (CHT-11, **Q6**). Every response shows only the caller's own read position (PRD Q5).
- **Edit and delete.** `PATCH` and `DELETE /v1/orgs/{orgId}/conversations/{id}/messages/{messageId}` for the
  sender's own USER messages, under the conversation lock (TRD 6.4). An edit adds 1 to `version` and publishes
  `MessageEdited` (CHT-14). A delete increments `version`, clears `body`, sets `deleted_at` and publishes `MessageDeleted`
  (CHT-15, CHT-21) (**Q7–Q10, Q12, Q14**).
- **Shared rate limit.** Sends, edits and deletes share `message-send` (10/s and 300/min per user),
  including retries and no-ops. The 11th attempt in one refill interval gets `429 RATE_LIMITED` with `Retry-After` (CHT-13, m11 Q5, **Q11**).
- **Labels in API data.** Apps can show "edited" (`editedAt`), "This message was deleted" (`deletedAt` with null
  `text`) and "Removed member" (the other person's `status`) (CHT-14, CHT-15, ORG-09, **Q2**).
- **Tests.** Sorting, unread counts, forward-only and private read state, sender-only edit and delete, no text left
  after delete, and 429 on the 11th message in one second. F3 step 6 over REST: Ines reads the DM and her unread
  count is 0 (development guide).
- **Isolation.** Tenant and conversation cases for the four new operations, in the PR that adds each one (TRD 12.4).
- **Local tools.** `dev/http/direct-messages.http` covers list, read, edit and delete. `make seed` still works twice
  in a row with the send limit on (**Q13**).

The tables "Deliverable → test" and "Requirement → test" near the end map each point to its test.

## Baseline before PR 1

- `main` is at `e2c2977` with milestones 1–4 and 6–11. The working tree is clean. `docs/` and `AGENTS.md` are
  ignored by Git. `docs/m11_prs.md` was added with force. This file stays untracked until you add it the same way.
- **Chat from milestone 11:**
  - Services: `DirectConversationService` (open, get), `MessageService` (send), `MessageHistory`,
    `JdbcConversationAccess`.
  - Store: `OrgScope`, `ConversationLock`, `ChatWriteAccess.lockAndCheck` (shared organization lock, then a fresh
    `CHAT_USE` check), `ConversationRepository` (`view`, `findDirect`, `insertDirect`, `allocate`),
    `ConversationMemberRepository` (`activeIds`, `activeConversationIds`, `isParticipant`, `markOwnMessageRead` with
    `greatest`), `MessageRepository` (`visibleRange`, `findSent`, `insertUser`).
  - Web: `ConversationController`, `MessageController`, `ConversationResponse` (7 fields), `MessageResponse`
    (already has `version`, `editedAt` and `deletedAt`), `ConversationIds.parse` (field `id` only),
    `ChatOpenApiConfiguration`.
  - Events: `MessagePosted`, `ConversationCreated`, `ConversationKind`, `SystemMessage`, `SystemEventType`.
    No production listener exists, so no publication rows are written.
  - `ChatErrorCode`: `CONVERSATION_NOT_FOUND`, `PARTICIPANT_NOT_ACTIVE`, `NOT_ACTIVE_MEMBERS`.
- **Database:** Flyway V1–V14. V14 already has `version`, `edited_at`, `deleted_at`, the tombstone check and the
  SYSTEM check. `lalo_app` has SELECT, INSERT and UPDATE on the three Chat parents. Milestone 12 needs no migration
  (F8).
- **Organizations:** `MemberDirectory.activeMembers` and `displayNames`, each up to 1,000 IDs.
- **Shared:** `CursorPage.fromLookahead`, `CursorQuery`, `CursorCodec` (`JsonCursorCodec`), `@RateLimited`,
  `RateLimiter`, `Text.multiLine`, `@CodePointLength`, `Visibility.orNotFound`, `CommonErrorCode.FORBIDDEN`.
  `OpenApiConfiguration` documents 429 with `Retry-After` on every `@RateLimited` operation.
- **Rate limits:** `application.yaml` configures `message-send` (key `user`, 10 per 1 s and 300 per 1 min). No route
  uses it. `BucketRateLimiterTests` already has "CHT-13: both send limits apply to the same user and refill
  independently" with a controlled clock and the production policy.
- **Contract:** `api/openapi.json` has 21 operations. Milestone 12 adds four, for 25.
- **Isolation:** `TenantIsolationCatalog` has four Chat cases. `ConversationIsolationCatalog` has four cases.
  `ConversationCase.Listing` exists, but no case uses it yet.
- **Tests to reuse:** `SendFixture`, `ChatRequests`, `ChatRows` (`direct`, `group`, `bulkGroups`, `messages`),
  `ChatEventRecorder`, `OwnerJdbc`, `LockWaits`, `MembershipRows`, `ProblemAssertions`, the `Scenario` style of
  `ChatEventsModuleIT`, the real-token `DirectMessageFlowIT`, `ChatLogPrivacyIT`, `SendConcurrencyIT` (lock holding
  and exit races).
- **Local tools:** `dev/seed/seed.sh` creates three Acme DMs with 120 messages and stops on any 429.
  `dev/http/direct-messages.http` walks through F3 steps 1–4.
- **Not run for this plan:** `make test` and `make verify`. I read the code and the documents only. See
  [Checks pending at planning time](#checks-pending-at-planning-time).

---

## Facts that shape the plan

| #   | Fact | Consequence |
| --- | --- | --- |
| F1  | `RateLimitInterceptor` runs in `preHandle` at `WebOrder.RATE_LIMIT` (300). Spring reads and validates the body later. | Invalid bodies, hidden conversations and stored retries all use a token. This matches TRD 8.3 step 2 ("including on retries"). Tests count tokens this way. |
| F2  | `BucketRateLimiter` uses `refillIntervally`. The window starts when the bucket is first used, not at a calendar second. With Valkey the bucket uses the client clock, so an HTTP test cannot control time. | The 429 test starts 11 sends together at a barrier. The existing unit test with a controlled clock keeps covering the 300/min window. |
| F3  | Spring Boot replaces a whole list when a higher-priority source sets any element of it. | A test that raises `message-send` must set `key` and both limits with `capacity` and `period`. |
| F4  | `SendConcurrencyIT` sends 25 messages per user in parallel and five rounds of 20 from two users. | It needs a higher test quota (m11 Q5). The other Chat ITs send only a few messages per random user. |
| F5  | `seed.sh` stops on any 429. It sends 120 messages back to back with two users taking turns. | With the limit on, the seed would stop after about ten sends per user. **Q13**. |
| F6  | `JsonCursorCodec` fails on null creator properties, unknown fields and type coercion. | The list position cannot contain a null `lastMessageAt` (**Q5**). |
| F7  | A send allocates `last_seq` and inserts its message in one transaction. A rollback consumes nothing. | Every `last_seq > 0` names a stored message. The preview joins `chat.message` on `seq = last_seq` through the primary key. |
| F8  | V14 enforces the tombstone shape for USER rows (`(body IS NULL) = (deleted_at IS NOT NULL)`) and forbids edit and delete of SYSTEM rows. `lalo_app` has UPDATE and no DELETE on `chat.message`. | No migration. The next free Flyway version stays V15. |
| F9  | `markOwnMessageRead` uses `greatest(last_read_seq, :seq)`. Group joins in 14 set `last_read_seq` to the join sequence minus 1. | PUT read uses the same forward-only rule. The unread count stays at zero or above if PUT never stores more than `last_seq` (**Q6 b**). |
| F10 | `MemberDirectory.displayNames` returns names of present **and former** members. `activeMembers` returns the active subset. Both accept up to 1,000 IDs. | One call of each per page (up to 101 rows with lookahead). Ask for names of active people only, so former members' names never leave Organizations through Chat (**Q2 a**). |
| F11 | `ConversationResponse` is the body of `POST …/direct` and `GET …/{id}`. | New fields appear on both. The change is additive. |
| F12 | `OpenApiConfiguration` adds a 429 response with `Retry-After` to each `@RateLimited` operation. | No manual OpenAPI work for the limit. |
| F13 | PostgreSQL `left(text, n)` counts characters. In a UTF-8 database a character is a code point. | SQL reads at most 201 code points of the newest message. Java then finds a safe cut (**Q3 b**). |
| F14 | `IsolationClient.request` needs a value for every UUID path parameter. `ConversationIsolationEngine.byId` passes only the conversation ID. `listing()` loops over every `Kind` and calls `conversation(kind)`, which `ChatConversationWorld` rejects for groups. | The engine and the worlds change in PRs 3 and 5. |
| F15 | `TenantIsolationEngine` P6 compares list items with every B row of one table. P7 compares Ahmed's items with Gus's pages. A conversation list depends on the caller. `TenantWorld` gives Ahmed only one Acme DM, but P7 needs a `nextCursor` at `limit=1`. | P6 and P7 change for caller-specific lists, and Ahmed gets a second Acme DM (PR 3). |
| F16 | PostgreSQL keeps the old row version until vacuum. WAL and backups keep it longer (TRD 7.6: 30 days PITR and 12 monthly copies). | "No text left after delete" can only cover live data. **Q12**. |

---

## Where the code goes

TRD 6.3 gives the layout. Keep everything under `internal` package-private where possible.

```text
com.lalo.chat
  events/MessageEdited.java                       TRD 6.5; toString() without the body (Q14)          (PR 1)
  events/MessageDeleted.java                      TRD 6.5 (Q8 b, Q14)                                  (PR 1)
  events/ConversationRead.java                    TRD 6.5; the reader's own position only               (PR 1)
  internal/ChatErrorCode.java                     + MESSAGE_NOT_FOUND, MESSAGE_DELETED (Q9)             (PR 1)
  internal/conversation/ConversationView.java     + otherUser, lastMessage, unreadCount()               (PR 2)
  internal/conversation/Person.java               other person: user ID, name or null, status (Q2)     (PR 2)
  internal/conversation/ConversationPeople.java   activeMembers and displayNames for one page           (PR 2)
  internal/conversation/DirectConversationService attaches people on open and get                       (PR 2)
  internal/conversation/ConversationList.java     one page of the caller's conversations                (PR 3)
  internal/conversation/ConversationPosition.java cursor position (Q5)                                  (PR 3)
  internal/conversation/ReadStateService.java     mark as read (Q6)                                     (PR 4)
  internal/message/Recipients.java                active participants filtered by the organization      (PR 5)
                                                  (moved out of MessageService, used by send too)
  internal/message/MessageChangeService.java      edit (PR 5) and delete (PR 6)
  internal/store/ConversationRepository.java      summary columns and preview join (PR 2), page (PR 3)
  internal/store/ConversationMemberRepository.java advanceRead (PR 4)
  internal/store/MessageRepository.java           find (PR 5), edit (PR 5), delete (PR 6)
  internal/web/ConversationController.java        GET list (PR 3), PUT read (PR 4)
  internal/web/MessageController.java             @RateLimited on send (PR 1), PATCH (PR 5), DELETE (PR 6)
  internal/web/ConversationResponse.java          + unreadCount, otherUser, lastMessage (Q1)            (PR 2)
  internal/web/PersonResponse.java                userId, displayName, status (Q2)                      (PR 2)
  internal/web/MessagePreviewResponse.java        preview schema (Q3)                                   (PR 2)
  internal/web/PreviewText.java                   cut at a grapheme boundary within 200 code points     (PR 2)
  internal/web/ConversationController.java        kind and shared CursorQuery                           (PR 3)
  internal/web/ReadRequest.java                   lastReadSeq                                           (PR 4)
  internal/web/EditMessageRequest.java            text, normalized like a send                          (PR 5)
  internal/web/ConversationIds.java               parse(value, field) for id and messageId              (PR 5)
  internal/web/ChatOpenApiConfiguration.java      documents MESSAGE_NOT_FOUND on …/{messageId}          (PR 5)
dev/seed/seed.sh                                  wait and repeat a send after 429 (Q13)                (PR 1)
dev/http/direct-messages.http, http-client.env.json   list, read (F3 step 6), edit, delete              (PR 3–6)
```

Tests:

```text
src/test/java/com/lalo/chat/
  SendRateLimitIT             CHT-13 over HTTP: the 11th send in a second, retries, other users          (PR 1)
  HighQuotaSendFixture        SendFixture with a high message-send quota, shared by both concurrency ITs (PR 1)
  ConversationSummaryIT       detail and DM open: unread count, preview, other person, ORG-09 label     (PR 2)
  ConversationListIT          CHT-10 order, paging, kind filter, visibility, CHT-11                     (PR 3)
  ReadStateIT                 CHT-11 forward only, clamp, parallel devices, privacy, ConversationRead   (PR 4)
  MessageEditIT               CHT-14 sender only, rules, errors, visibility                             (PR 5)
  MessageDeleteIT             CHT-15, CHT-21 no text left, tombstone, repeat                            (PR 6)
  MessageChangeConcurrencyIT  parallel edits, edit against delete, both exit orders                     (PR 5, 6)
  ChatEventsModuleIT          + MessageEdited, MessageDeleted, ConversationRead with Scenario           (PR 4–6)
  ChatLogPrivacyIT            + edited text and delete paths at production INFO and local DEBUG         (PR 5, 6)
src/test/java/com/lalo/chat/events/ChatEventsTests          + three records (Docker-free)                (PR 1)
src/test/java/com/lalo/chat/internal/web/
  PreviewTextTests            emoji sequences, flags, combining marks, 200 and 201 code points         (PR 2)
  ConversationResponseSchemaTests  allow-list of read-related properties (CHT-11)                      (PR 2)
  EditMessageRequestTests     normalization and toString()                                             (PR 5)
src/test/java/com/lalo/shared/internal/web/ConversationPositionTests   strict cursor decoding          (PR 3)
src/test/java/com/lalo/DirectMessageFlowIT                  + F3 step 6 with real tokens                 (PR 4)
src/test/java/fixture/chat/ChatRequests.java                + list, read, edit, delete                   (PR 2–6)
src/test/java/fixture/chat/ChatRows.java                    + times, read positions, SYSTEM row          (PR 3, 5)
src/test/java/fixture/isolation/
  Resource.A_MESSAGE, TenantWorld (message IDs, second Acme DM for Ahmed),
  TenantIsolationEngine (P6 and P7 for caller-specific lists)                                          (PR 3, 5)
  conversation/ConversationWorld (+ kinds(), message(kind)), ChatConversationWorld,
  ProbeConversationWorld, ConversationIsolationEngine (messageId, supported kinds)                     (PR 3, 5)
src/test/java/com/lalo/TenantIsolationCatalog.java, ConversationIsolationCatalog.java   new entries    (PR 3–6)
```

## PR order

| PR | Branch | Content | Needs |
| --- | --- | --- | --- |
| 0 | — | **Complete** · [Design decisions](#design-decisions), TRD 0.3.16, changelog, AGENTS.md and guide | — |
| 1 | `m12/pr01` | **Complete** · Event records, error codes, `message-send` on sends, 429 test, test quota, seed retry | 0 |
| 2 | `m12/pr02` | **Complete** · Conversation summary on detail and DM open: unread count, preview, other person | 1 |
| 3 | `m12/pr03` | **Complete** · Conversation list with cursor and `kind`; list isolation cases and engine changes | 2 |
| 4 | `m12/pr04` | **Complete** · `PUT …/read`, `ConversationRead`, F3 step 6 and read isolation cases | 3 |
| 5 | `m12/pr05` | **Complete** · Edit, `MessageEdited`, shared change path; message isolation (`A_MESSAGE`, engine) | 2 |
| 6 | `m12/pr06` | **Complete** · Delete, `MessageDeleted`, no text left after delete | 5 |
| 7 | `m12/pr07` | **Complete** · Platform handoff, documents, clean local acceptance and reports | all |

PR 4 needs the list from PR 3 for F3 step 6. PR 5 can start after PR 2.
Merge PRs 3–5 in order because all three touch the isolation fixtures.
Each PR that adds an operation also adds its
tenant case, its conversation case and the regenerated `api/openapi.json` (AGENTS.md).

**Not in this milestone:** real-time delivery of the four events and `conversation.read` (13); group fields in list
items and names in history (14, **Q2 d**); system messages (14); removal of deleted text from search (16); the
"Deleted user" label (20); load tests (13).

---

## PR 0 — Decisions (docs only)

### Step 0.1 — Record the answers

**Complete.** Recorded [Q1–Q14](#design-decisions), updated the steps and aligned
[AGENTS.md](../AGENTS.md#chat-and-direct-messages), the [development guide](Lalo_backend_Phase_1_development_guide_v2.md#milestone-12-conversation-list-read-state-edit-and-delete)
and [TRD 0.3.16](TRD-changelog.md#0316--2026-12-15). See [Reports](#reports) for the documentation checks.

---

## PR 1 — Events, error codes and the send rate limit

Why first: the limit changes how every later send test and the seed behave. The records and codes are small and let
PRs 4–6 publish without touching the events package again.

### Step 1.1 — Event records (Q8 b, Q14)

Files: `src/main/java/com/lalo/chat/events/MessageEdited.java`, `MessageDeleted.java`, `ConversationRead.java`.

```java
/** TRD 6.5. Published only for a real change. participantIds were read under the conversation lock. */
public record MessageEdited(UUID messageId, ConversationId conversationId, OrgId orgId, long seq, int version,
        List<UserId> participantIds, String body, Instant editedAt) {
    public MessageEdited {
        // requireNonNull for every field; seq >= 1; version >= 2 (an edit always follows version 1)
        participantIds = List.copyOf(participantIds);
    }

    @Override
    public String toString() {
        return "MessageEdited[messageId=" + messageId + ", conversationId=" + conversationId.value() + ", seq=" + seq
                + ", version=" + version + ", participants=" + participantIds.size() + ", body=<redacted>]";
    }
}

/** TRD 6.5. The text is gone before this event exists. version grew by one (Q8 b). */
public record MessageDeleted(UUID messageId, ConversationId conversationId, OrgId orgId, long seq, int version,
        List<UserId> participantIds, Instant deletedAt) {}   // same checks: seq >= 1, version >= 2, list copy

/** TRD 6.5, CHT-11. Realtime sends it only to the devices of userId (milestone 13). */
public record ConversationRead(ConversationId conversationId, OrgId orgId, UserId userId, long lastReadSeq) {}
        // requireNonNull; lastReadSeq >= 0
```

Tests (`ChatEventsTests`, Docker-free): null and range checks, immutable copies, and no body canary in
`MessageEdited.toString()`.

Proof:

```bash
DOCKER_HOST=tcp://127.0.0.1:9 make test
```

### Step 1.2 — Error codes (Q9)

File: `src/main/java/com/lalo/chat/internal/ChatErrorCode.java`.

```java
MESSAGE_NOT_FOUND(404, "We could not find this message."),
MESSAGE_DELETED(409, "This message was deleted.");
```

Another person's message or a SYSTEM message uses Shared's `403 FORBIDDEN` with a detail (Q9). The reviewed 403 set
stays the same. `ErrorCodeCatalogTests` picks the new codes up.

Proof: `DOCKER_HOST=tcp://127.0.0.1:9 make test`.

### Step 1.3 — `message-send` on sends (CHT-13)

File: `src/main/java/com/lalo/chat/internal/web/MessageController.java`.

```java
@RateLimited("message-send")                 // TRD 8.3 step 2: before the handler, also for retries (F1)
@RequiresPermission(Permission.CHAT_USE)
@NotIdempotent(reason = "clientMessageId deduplicates sends in the database (TRD 8.3).")
@PostMapping(path = "/v1/orgs/{orgId}/conversations/{id}/messages", consumes = MediaType.APPLICATION_JSON_VALUE)
ResponseEntity<MessageResponse> send(…)
```

Order per request: permission (100), no idempotency step (`@NotIdempotent`), rate limit (300), then body validation and
the service. A denial at 100 uses no token. `OpenApiConfiguration` adds the 429 response (F12).

### Step 1.4 — A higher quota only for the concurrency tests (F3, F4)

File: `src/test/java/com/lalo/chat/HighQuotaSendFixture.java`. `SendConcurrencyIT` extends it now.
`MessageChangeConcurrencyIT` extends it in PR 5, so both share one cached context.

```java
/** m11 Q5: only the concurrency tests raise message-send. Spring replaces the whole list, so set every field (F3). */
@TestPropertySource(properties = {
    "lalo.rate-limits.policies.message-send.key=user",
    "lalo.rate-limits.policies.message-send.limits[0].capacity=10000",
    "lalo.rate-limits.policies.message-send.limits[0].period=1s",
    "lalo.rate-limits.policies.message-send.limits[1].capacity=10000",
    "lalo.rate-limits.policies.message-send.limits[1].period=1m"
})
abstract class HighQuotaSendFixture extends SendFixture {}
```

Production defaults do not change. Every other test keeps 10/s and 300/min.

### Step 1.5 — Seed waits after 429 (Q13 a, F5)

File: `dev/seed/seed.sh`.

```bash
# In api_request, replace the 429 branch:
  if [[ $code == 429 ]]; then
    delay=$(awk 'tolower($1)=="retry-after:" {print int($2)}' <<<"$result")
    if [[ ${wait_when_limited:-false} == true ]]; then
      if (( delay < 1 )); then delay=1; fi
      sleep "$delay" || exit 1
      return 75
    fi
    fail "Too many requests. Wait $delay seconds before running make seed again."
  fi

# CHT-13 allows 10 sends per second per user. The fixed clientMessageId makes a repeat safe (CHT-07).
send_seed_message() {
  local attempt
  for attempt in 1 2 3 4 5; do
    wait_when_limited=true api_request "$@" >/dev/null && return
    [[ $? == 75 ]] || exit 1
  done
  api_request "$@" >/dev/null   # sixth and final attempt, ordinary 429 failure
}
```

`ensure_dm` calls `send_seed_message "$auth" "$route" -H 'Content-Type: application/json' -d "$payload"`.
Only sends wait. Allow one initial attempt and at most five retries with the same payload and ID.
Test success on attempt six and failure on six consecutive 429s. Other routes still stop on 429.
Keep text out of the output.

### Step 1.6 — Tests

`SendRateLimitIT` (extends `SendFixture`, production limits):

| Test | Checks |
| --- | --- |
| `CHT-13: the 11th message in one second gets 429 RATE_LIMITED` | One user starts 11 sends with different `clientMessageId` values at a barrier. Exactly ten 201 and one 429. The 429 body matches the Problem Details of `RateLimitIT` (`RATE_LIMITED`, simple English title, `traceId`) and has `Retry-After: 1`, no `Location` and no message data. PostgreSQL has ten messages and `last_seq` 10. `ChatEventRecorder` saw ten `MessagePosted`. |
| `CHT-13: retries use the same limit` | Ten sends of one `clientMessageId` (one 201, nine 200) leave no token. The 11th request gets 429 and changes nothing. |
| `CHT-13: the limit belongs to each user` | Right after the 429 the other participant sends with 201. |
| `CHT-13: the bucket refills` | After `Retry-After` the first user sends with 201 (Awaitility, at most 3 s). |
| `CHT-13: a request that fails later still uses a token` | Ten sends to a random conversation ID (404) or with blank text (400), then a valid send: 429 (F1). |
| OpenAPI | The send operation documents 429 with `Retry-After` (`OpenApiContractIT` drift check after `make openapi`). |

Also run every Chat IT and both isolation suites. They must pass unchanged. If one sends more than ten messages per
user per second, use `ChatRows` for setup or pace the requests. Reserve higher quotas for the two concurrency suites.

Proof:

```bash
make openapi                                   # the send operation gains 429 with Retry-After
DOCKER_HOST=tcp://127.0.0.1:9 make test
make it T=SendRateLimitIT,SendConcurrencyIT,SendMessageIT,MessageHistoryIT,DirectMessageFlowIT,IsolationSuitesIT,OpenApiContractIT
make up && make run                            # in another shell
make seed && make seed                         # both succeed; the first may pause for Retry-After
```

---

## PR 2 — Conversation summary on detail and DM open

Why before the list: the list and the read response reuse this summary (Q1 a).

### Step 2.1 — Summary query

File: `src/main/java/com/lalo/chat/internal/store/ConversationRepository.java`. `VISIBLE` gains the unread count, the
DM peer and the newest message.

```sql
select c.id, c.kind, c.created_at, c.last_seq, c.last_message_at, m.last_read_seq,
       case when c.kind = 'DIRECT'
            then case when c.user_low = :caller then c.user_high else c.user_low end end as other_user_id,
       lm.id as last_id, lm.seq as last_message_seq, lm.kind as last_kind, lm.sender_id as last_sender_id,
       lm.version as last_version,
       left(lm.body, 201) as last_text,                                -- F13, Q3 b
       lm.created_at as last_created_at, lm.edited_at as last_edited_at, lm.deleted_at as last_deleted_at
from chat.conversation c
join chat.conversation_member m on m.conversation_id = c.id and m.org_id = c.org_id
left join chat.message lm on lm.org_id = c.org_id and lm.conversation_id = c.id and lm.seq = c.last_seq   -- F7
where c.org_id = :org and c.status = 'ACTIVE' and m.user_id = :caller and m.status = 'ACTIVE'
```

`ConversationView` gains `@Nullable LastMessage lastMessage` and `@Nullable Person otherUser` (filled in Step 2.2)
and `long unreadCount() { return lastSeq - lastReadSeq; }`. The row mapper builds `LastMessage` only when `last_id`
is not null. The query reads only the caller's own `last_read_seq` (CHT-11).

### Step 2.2 — The other person (Q2)

Files: `internal/conversation/Person.java`, `ConversationPeople.java`.

```java
public record Person(UserId userId, @Nullable String displayName, Status status) {
    public enum Status { ACTIVE, REMOVED }   // DELETED from milestone 20 (Q2 c)
    @Override public String toString() { return "Person[userId=" + userId.value() + ", status=" + status + "]"; }
}

/** ORG-09 (Q2 a, b): names only for active members. LEFT and REMOVED both show as REMOVED. */
@Component
class ConversationPeople {
    List<ConversationView> attach(OrgId org, List<ConversationView> views) {
        var ids = views.stream().map(ConversationView::otherUserId).filter(Objects::nonNull).map(UserId::new)
                .collect(toCollection(LinkedHashSet::new));            // up to 101 with lookahead (F10)
        var active = directory.activeMembers(org, ids);
        var names = directory.displayNames(org, active);              // never ask for former members' names
        return views.stream().map(v -> v.withOtherUser(person(v.otherUserId(), active, names))).toList();
    }
}
```

`DirectConversationService.openDirect` and `get` call `people.attach` before they return. Use a single
read-only REPEATABLE READ transaction per GET summary or list page so membership and name
lookups share a snapshot. DM open and PUT read already hold the shared organization lock.
A name change shows on the next request.

### Step 2.3 — Preview text (Q3 b)

File: `internal/web/PreviewText.java`.

```java
/** Q3 b: at most 200 code points, cut only at a grapheme boundary. The input has at most 201 code points (F13). */
final class PreviewText {
    static final int MAX_CODE_POINTS = 200;

    record Cut(String text, boolean truncated) {}

    static Cut of(String text) {
        if (text.codePointCount(0, text.length()) <= MAX_CODE_POINTS) return new Cut(text, false);
        int limit = text.offsetByCodePoints(0, MAX_CODE_POINTS);
        var graphemes = BreakIterator.getCharacterInstance(Locale.ROOT);   // extended grapheme clusters from JDK 20
        graphemes.setText(text);
        int end = graphemes.preceding(limit + 1);                          // last boundary at or before the limit
        return new Cut(text.substring(0, Math.max(end, 0)), true);
    }
}
```

Keep the full prefix and one code point of lookahead to test the boundary at the limit. Add no
ellipsis. For null text skip the cut and return null with `textTruncated: false`.

### Step 2.4 — Response (Q1)

Files: `ConversationResponse.java`, `PersonResponse.java`, `MessagePreviewResponse.java`.

```java
record ConversationResponse(
        UUID id, ConversationKind kind, Instant createdAt, long lastSeq,
        @Schema(types = {"string", "null"}) @Nullable Instant lastMessageAt,
        long lastReadSeq,                                  // the caller's own position only (CHT-11)
        long unreadCount,                                  // lastSeq − lastReadSeq (TRD 7.3)
        @Schema(types = {"string", "null"}) @Nullable UUID otherUserId,   // kept for compatibility (Q1 b)
        @Nullable PersonResponse otherUser,                // DM only (Q2)
        @Nullable MessagePreviewResponse lastMessage) {}   // null before the first message (Q3 d)

record PersonResponse(UUID userId, @Schema(types = {"string", "null"}) @Nullable String displayName,
        Person.Status status) {}                           // toString() without the name

record MessagePreviewResponse(UUID id, long seq, MessageKind kind, @Nullable UUID senderId, int version,
        @Nullable String text, boolean textTruncated, Instant createdAt,
        @Nullable Instant editedAt, @Nullable Instant deletedAt) {}   // toString() without text
```

Document `status` with "Clients must accept new values." (Q2 c). Document that `text` is null for a deleted message.

### Step 2.5 — Tests

`ConversationSummaryIT` (`@AccessWebTest`, users through `MembershipRows`, DMs and messages through the API):

| Test | Checks |
| --- | --- |
| `CHT-10: a new DM has no preview and no unread messages` | 201 and 200 bodies of `POST …/direct` and `GET …/{id}`: `lastMessage` null, `unreadCount` 0, `otherUser` with the peer's display name and `ACTIVE`, `otherUserId` equal to `otherUser.userId`. |
| `CHT-10: the preview shows the newest message` | A sends three messages. B sees `lastMessage.seq` 3 with the exact text, `textTruncated` false and `unreadCount` 3. A sees `unreadCount` 0. |
| `CHT-10: a long preview is cut at a character boundary` | A message of 300 family emoji (ZWJ sequences): the preview has at most 200 code points, ends after a complete emoji and has `textTruncated` true. History still returns the full text. |
| `ORG-09: the other person shows as a removed member` | Peer REMOVED, then a second fixture with peer LEFT: `otherUser.status` is `REMOVED`, `displayName` null, `userId` kept. History still works (CHT-12). |
| `CHT-11: each participant sees only their own read state` | With `lastSeq` 7, A at 7 and B at 2 (owner SQL for B): A sees `lastReadSeq` 7 and `unreadCount` 0. B sees 2 and 5. Neither body contains the other's position in any field. |
| Concurrent exit | Pause between the two directory calls while the peer leaves. Verify the page is consistent with its snapshot and the next request shows `REMOVED` with no name. |
| Fresh names | After `PATCH /v1/me` changes the peer's display name, the next detail shows the new name. |
| Group fixture | A GROUP row from `ChatRows`: `otherUser` and `otherUserId` null, preview of the newest message. |

`PreviewTextTests` (Docker-free): 199, 200 and 201 code points; a flag pair, a skin-tone emoji, a ZWJ family and a
combining accent across the limit; right-to-left text; text that is only one long cluster (empty cut, truncated true).

`ConversationResponseSchemaTests` (Docker-free): the `ConversationResponse` schema in `api/openapi.json` has
exactly the expected property names. The only read-related ones are `lastReadSeq` and `unreadCount` (CHT-11). This
fails if a later PR adds a field such as another participant's position.

Proof:

```bash
make openapi                                   # ConversationResponse, PersonResponse, MessagePreviewResponse
DOCKER_HOST=tcp://127.0.0.1:9 make test
make it T=ConversationSummaryIT,DirectConversationIT,SendMessageIT,IsolationSuitesIT,OpenApiContractIT
```

---

## PR 3 — Conversation list (CHT-10)

### Step 3.1 — Parameters

File: `internal/web/ConversationListQuery.java`.

```java
record ConversationListQuery(
        @Nullable @Schema(description = "DIRECT or GROUP. Upper case only.") ConversationKind kind,
        @Nullable @Size(max = CursorQuery.MAX_CURSOR_LENGTH) @Schema(description = "Use nextCursor from the previous page.") String cursor,
        @Nullable @Min(1) @Max(100) @Schema(defaultValue = "50") Integer limit) {}
```

An unknown or lower-case kind gives `400 VALIDATION_FAILED` on `kind` with `INVALID_FORMAT` (m11 Q6). Check that the
existing enum binding does this, as for the member `status` filter.

### Step 3.2 — Position (Q5)

File: `internal/conversation/ConversationPosition.java`.

```java
/** Q5. No nulls: JsonCursorCodec rejects them (F6). Without messages, lastMessageAt is the epoch. */
public record ConversationPosition(int version, String sort, UUID orgId, String kind, boolean hasMessages,
        Instant lastMessageAt, UUID id) {
    public ConversationPosition {
        if (version != 1 || !"lastMessageAtDesc".equals(sort)) throw new IllegalArgumentException();
        if (!Set.of("ALL", "DIRECT", "GROUP").contains(kind)) throw new IllegalArgumentException();
        Objects.requireNonNull(lastMessageAt);
        if (!hasMessages && !Instant.EPOCH.equals(lastMessageAt)) throw new IllegalArgumentException();
        Objects.requireNonNull(orgId);
        Objects.requireNonNull(id);
    }
}
```

The service rejects a position whose `orgId` or `kind` differs from the request with `400 VALIDATION_FAILED` on
`cursor` with `INVALID_FORMAT` (Q5 b). Keep microsecond precision (Q5 c).

### Step 3.3 — Page query (Q4)

File: `ConversationRepository.page(OrgId, UserId, @Nullable ConversationKind, @Nullable ConversationPosition, int)`.
Same columns as Step 2.1, driven from the caller's member rows (TRD 7.3):

```sql
from chat.conversation_member m
join chat.conversation c on c.id = m.conversation_id and c.org_id = m.org_id
left join chat.message lm on lm.org_id = c.org_id and lm.conversation_id = c.id and lm.seq = c.last_seq
where m.org_id = :org and m.user_id = :caller and m.status = 'ACTIVE' and c.status = 'ACTIVE'
  %s                                              -- kind:  and c.kind = :kind
  %s                                              -- after: one of the two conditions below
order by c.last_message_at desc nulls last, c.id desc
limit :limit
```

```sql
-- after a conversation with messages
and (c.last_message_at < :at or (c.last_message_at = :at and c.id < :id) or c.last_message_at is null)
-- after a conversation without messages
and c.last_message_at is null and c.id < :id
```

The order is the same as `ConversationAccess` (TRD 6.4). Each page sorts the caller's active conversations. Most
users have fewer than 500 (TRD 11.3). Record `EXPLAIN` output for 1,000 conversations in the PR report.

### Step 3.4 — Service

File: `internal/conversation/ConversationList.java`.

```java
@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
public CursorPage<ConversationView> page(OrgId org, UserId caller, @Nullable ConversationKind kind,
        @Nullable String cursor, int limit) {
    scope.enter(org);
    var after = cursor == null ? null : position(cursor, org, kind);          // 400 on cursor (Q5 b)
    var rows = people.attach(org, conversations.page(org, caller, kind, after, limit + 1));
    return CursorPage.fromLookahead(rows, limit, v -> ConversationPosition.of(org, kind, v), v -> v, cursors);
}
```

### Step 3.5 — Controller

```java
@Operation(description = "Your conversations, newest message first. Conversations without messages come last. "
        + "New messages can move a conversation above your cursor. Refresh from the first page.")   // Q4 b
@RequiresPermission(Permission.CHAT_USE)
@GetMapping("/v1/orgs/{orgId}/conversations")
CursorPage<ConversationResponse> list(CurrentUser me, @PathVariable UUID orgId,
        @ParameterObject @Valid ConversationListQuery query) { … }
```

### Step 3.6 — Tests

`ChatRows` gains `lastMessageAt(conversation, instant)` and `readTo(conversation, user, seq)` for owner SQL setups.

`ConversationListIT`:

| Test | Checks |
| --- | --- |
| `CHT-10: conversations are sorted by the time of the last message` | Three DMs with messages in a known order. Newest first. A new message in the oldest DM moves it to the top. |
| `CHT-10: conversations without messages come last` | Two empty DMs after all others, higher ID first (Q4 a). |
| `CHT-10: equal times sort by ID` | Owner SQL gives three DMs the same `last_message_at` with microseconds. Order is `id DESC`. |
| `CHT-10: pages return every conversation once` | 120 conversations (`ChatRows`, some without messages, some with equal times). `limit=50` gives 50, 50, 20 and `nextCursor` null at the end. No duplicates, no gaps, same order as one `limit=100` read plus its next page. |
| `CHT-10: a conversation that moves up is never returned twice` | Read page 1, send in a conversation on page 1 and in one on page 2, read the rest. No ID appears twice. The moved page 2 conversation is first on a new page 1 (Q4 b). |
| `CHT-10: the kind filter` | `DIRECT` returns DMs, `GROUP` returns the `ChatRows` group. `direct` and `CHANNEL` give 400 on `kind` with `INVALID_FORMAT`. |
| `CHT-10: the unread count is lastSeq minus lastReadSeq` | A sends five, B reads to 2 (owner SQL in this PR). B's item shows 3, A's shows 0. |
| Cursor rules | Malformed, padded, 513 characters, other version, other organization's cursor and a cursor from another `kind`: 400 on `cursor` with `INVALID_FORMAT`. `limit` 0 and 101: 400 on `limit`. |
| Visibility | ENDED group rows and CLOSED groups are absent. Conversations of another organization are absent. A DM after the peer left is present with `REMOVED` (CHT-12, ORG-09). A former organization member gets 403 `NOT_A_MEMBER`. Empty result: `{"items":[],"nextCursor":null}`. |
| `CHT-11: the list shows only the caller's read state` | Same check as `ConversationSummaryIT` on list items. |

`ConversationPositionTests` (Docker-free): valid positions round-trip through `JsonCursorCodec`. Wrong version, sort,
kind, null fields, a non-epoch time without messages and unknown fields fail.

### Step 3.7 — Isolation (F14, F15)

- `TenantWorld`: Ahmed also opens a DM with Olivia in Acme, so his Acme list has a next cursor at `limit=1`.
- `TenantIsolationEngine`:
  - P6 compares Gus's B pages with Gus's active conversations in B (owner SQL), not with every B row.
  - P7 sends Ahmed's Acme cursor on B and expects `400 VALIDATION_FAILED` on `cursor` with `INVALID_FORMAT`, like
    invitations (Q5 b). Keep the privacy scan.
- `ConversationWorld` gains `Set<Kind> kinds()`. `listing()` loops over `w.kinds()` only. `ChatConversationWorld`
  returns `DIRECT`. `ProbeConversationWorld` returns what it builds.
- `listing()` also checks that the participant's own list contains the conversation, so the negative check is not
  empty. The hidden values already include the canary message, so a leaked preview fails the scan.

```java
// TenantIsolationCatalog
tenant("GET /v1/orgs/{orgId}/conversations"),

// ConversationIsolationCatalog
new Listing("GET /v1/orgs/{orgId}/conversations", "/id"),
```

Proof:

```bash
make openapi
DOCKER_HOST=tcp://127.0.0.1:9 make test           # both catalogs match the contract
make it T=ConversationListIT,IsolationSuitesIT,ConversationIsolationEngineIT,TenantIsolationNegativeIT,OpenApiContractIT
```

---

## PR 4 — Mark as read (CHT-11)

### Step 4.1 — Request

File: `internal/web/ReadRequest.java`.

```java
record ReadRequest(@NotNull @Min(0) Long lastReadSeq) {}   // Q6 a
```

### Step 4.2 — Forward-only update (Q6 b, c, f)

File: `ConversationMemberRepository.advanceRead`.

```sql
-- After locking the conversation and organization, update only an actual advance.
update chat.conversation_member m
   set last_read_seq = least(:seq, c.last_seq)
  from chat.conversation c
 where m.org_id = :org and m.conversation_id = :id and m.user_id = :caller and m.status = 'ACTIVE'
   and c.org_id = m.org_id and c.id = m.conversation_id and c.status = 'ACTIVE'
   and m.last_read_seq < least(:seq, c.last_seq)
returning m.last_read_seq
```

With visibility checked under the locks, an empty result means no advance. Read the scoped summary either way.

### Step 4.3 — Service

File: `internal/conversation/ReadStateService.java`.

```java
@Transactional(isolation = Isolation.READ_COMMITTED)
public ConversationView markRead(OrgId org, UserId caller, ConversationId id, long requested) {
    scope.enter(org);
    Visibility.orNotFound(lock.lock(org, id), CONVERSATION_NOT_FOUND);
    writeAccess.lockAndCheck(org, caller);
    if (!members.isParticipant(org, caller, id)) throw new ApiException(CONVERSATION_NOT_FOUND);
    members.advanceRead(org, id, caller, requested)
            .ifPresent(seq -> events.publishEvent(new ConversationRead(id, org, caller, seq)));   // Q6 e
    var view = Visibility.orNotFound(conversations.view(org, id, caller), CONVERSATION_NOT_FOUND);
    return people.attach(org, List.of(view)).getFirst();
}
```

Use `ConversationLock` and `ChatWriteAccess` in send order even for a no-op (Q6 f).
Keep both locks through transaction completion. A DM member row alone cannot prove organization access.
No `message-send` charge (Q6 g). Reading stays possible in a DM after the peer left (CHT-12).

### Step 4.4 — Controller

```java
@Operation(description = "Marks messages up to lastReadSeq as read. Read state only moves forward. "
        + "A value above lastSeq stores lastSeq. Only you can see your read state.")
@RequiresPermission(Permission.CHAT_USE)
@PutMapping(path = "/v1/orgs/{orgId}/conversations/{id}/read", consumes = MediaType.APPLICATION_JSON_VALUE)
ConversationResponse read(CurrentUser me, @PathVariable UUID orgId,
        @Parameter(schema = @Schema(type = "string", format = "uuid")) @PathVariable String id,
        @Valid @RequestBody ReadRequest request) { … }   // 200 with the caller's summary (Q6 d)
```

PUT needs no retry policy annotation. The AGENTS.md rule covers POST only.

### Step 4.5 — Tests

`ReadStateIT`:

| Test | Checks |
| --- | --- |
| `CHT-11: marking read updates lastReadSeq and the unread count` | A sends five. B sets 3: 200 with `lastReadSeq` 3 and `unreadCount` 2. Detail and list agree. One `ConversationRead(…, B, 3)`. |
| `CHT-11: read state only moves forward` | B sets 2 after 3: 200 with 3, no row change (`xmin` unchanged), no event. Setting 3 again: the same. |
| `CHT-11: a value above lastSeq stores lastSeq` | B sets 1,000 with `lastSeq` 5: 200 with 5 and `unreadCount` 0 (Q6 b). |
| `CHT-11: parallel marks from two devices keep the highest value` | 20 parallel PUTs by B with random values up to `lastSeq`: the final value is the highest. Committed advances have distinct increasing values in write order. Count one event per advance regardless of delivery order. |
| Exit against PUT | Race removal and leave in both lock orders. If exit commits first, require 403 even for a no-op, no preview, write or event. If PUT wins, prove exit waits for commit or rollback. Race group participation loss for 404. |
| `CHT-11: another participant never sees my read position` | After B reads to 3, A's detail, list, send and history responses show only A's own values. |
| `CHT-11: reading history does not mark messages read` | History pages before and after leave B at the same value. |
| Validation | Missing, null, −1, `1.5`, `"3"` and a number above `Long.MAX_VALUE`: 400 on `lastReadSeq` (`NOT_NULL`, `MIN`, `INVALID_FORMAT`). Malformed `id`: 400 on `id`. Wrong media type: 415. |
| Visibility | Non-participant Member and Owner: the same 404 as for a random ID. ENDED group row and CLOSED group: 404. Former organization member: 403. Remaining DM participant after peer exit: 200. |

`ChatEventsModuleIT`: a forward move publishes one `ConversationRead`. A lower or equal value publishes nothing.

### Step 4.6 — F3 step 6 over REST

- `DirectMessageFlowIT`: after Mehmet's first message, Ines lists the conversations and sees `unreadCount` 1. She sets
  `lastReadSeq` to the returned `lastSeq`. The response and her list show `unreadCount` 0. Mehmet's own view does not
  change. Display name: `F3 step 6 (CHT-11): Ines reads the DM and her unread count is 0`.
- `dev/http/direct-messages.http`:

```http
### F3 step 6. Ines lists her conversations. The DM shows unreadCount 1. Set the lastSeq variable to the returned lastSeq.
GET {{baseUrl}}/v1/orgs/{{orgId}}/conversations?limit=20
Authorization: Bearer {{inviteeToken}}

### F3 step 6. Ines reads the DM. The answer shows unreadCount 0.
PUT {{baseUrl}}/v1/orgs/{{orgId}}/conversations/{{conversationId}}/read
Authorization: Bearer {{inviteeToken}}
Content-Type: application/json

{"lastReadSeq": {{lastSeq}}}
```

### Step 4.7 — Isolation

```java
tenant("PUT /v1/orgs/{orgId}/conversations/{id}/read")
        .resource("id", A_CONVERSATION)
        .body(Map.of("lastReadSeq", 1)),

new ById("PUT /v1/orgs/{orgId}/conversations/{id}/read", Set.of(Kind.DIRECT), Map.of("lastReadSeq", 1)),
```

The state digest already covers `last_read_seq`, so a foreign PUT that moves a position fails C4 and the tenant
snapshot.

Proof:

```bash
make openapi
make it T=ReadStateIT,ChatEventsModuleIT,DirectMessageFlowIT,ConversationListIT,IsolationSuitesIT,OpenApiContractIT
```

---

## PR 5 — Edit (CHT-14)

### Step 5.1 — Request (Q7 a)

File: `internal/web/EditMessageRequest.java`.

```java
record EditMessageRequest(@Schema(maxLength = 10_000) @NotBlank @CodePointLength(max = 10_000) String text) {
    EditMessageRequest {
        text = Text.multiLine(text);   // the same rules as a send (TRD 12.7, CHT-04)
    }

    @Override
    public String toString() {
        return "EditMessageRequest[text=<redacted>]";
    }
}
```

### Step 5.2 — The shared change path (Q9, Q10)

Files: `internal/message/Recipients.java` (moved from `MessageService.activeInOrganization`, which now calls it),
`internal/message/MessageChangeService.java`.

```java
/** Q10 a: the send order. Conversation lock, shared organization lock and CHAT_USE, participation, then the message. */
private Target lockOwnMessage(OrgId org, UserId caller, ConversationId id, UUID messageId) {
    scope.enter(org);
    Visibility.orNotFound(lock.lock(org, id), CONVERSATION_NOT_FOUND);
    writeAccess.lockAndCheck(org, caller);
    var participants = members.activeIds(org, id);
    if (!participants.contains(caller)) throw new ApiException(CONVERSATION_NOT_FOUND);
    var message = Visibility.orNotFound(messages.find(org, id, messageId), MESSAGE_NOT_FOUND);
    if (message.kind() != MessageKind.USER || !caller.value().equals(message.senderId()))
        throw new ApiException(CommonErrorCode.FORBIDDEN, "You can only change your own messages.", Map.of(), null);
    return new Target(message, participants);
}

@Transactional(isolation = Isolation.READ_COMMITTED)
public MessageView edit(OrgId org, UserId caller, ConversationId id, UUID messageId, String text) {
    var target = lockOwnMessage(org, caller, id, messageId);
    if (target.message().deletedAt() != null) throw new ApiException(MESSAGE_DELETED);        // Q9
    if (text.equals(target.message().body())) return target.message();                         // Q7 c
    var edited = messages.edit(org, id, messageId, caller, text);
    events.publishEvent(new MessageEdited(edited.id(), id, org, edited.seq(), edited.version(),
            recipients.of(org, target.participants(), caller), text, edited.editedAt()));              // Q14 a
    return edited;
}
```

DM peer exit does not block an edit (Q7 g). For both kinds, `Recipients.of` filters the ordered list in
batches of at most 1,000 through `MemberDirectory.activeMembers`. Fail closed on lookup failure or a missing
sender. Keep the same check for group sends. Exclude an exited peer (Q14 a).

### Step 5.3 — Repository

File: `MessageRepository`.

```sql
-- find: the unique key (conversation_id, id) in one partition
select <COLUMNS> from chat.message where org_id = :org and conversation_id = :id and id = :messageId

-- edit (Q7 e). The WHERE repeats every rule, so the update must change exactly one row.
update chat.message
   set body = :body, version = version + 1,
       edited_at = greatest(clock_timestamp(), created_at, coalesce(edited_at, created_at))
 where org_id = :org and conversation_id = :id and id = :messageId
   and kind = 'USER' and sender_id = :caller and deleted_at is null
returning <COLUMNS>
```

An edit changes neither `last_seq`, `last_message_at`, the list order nor any unread count (Q7 f). A send retry
returns the current, edited message (Q7 h).

### Step 5.4 — Controller

```java
@Operation(description = "Changes the text of your own message. The same text rules as a send apply. "
        + "Apps show the label \"edited\" when editedAt is set.")
@RateLimited("message-send")                                       // Q11 b
@RequiresPermission(Permission.CHAT_USE)
@PatchMapping(path = "/v1/orgs/{orgId}/conversations/{id}/messages/{messageId}",
        consumes = MediaType.APPLICATION_JSON_VALUE)
MessageResponse edit(CurrentUser me, @PathVariable UUID orgId,
        @Parameter(schema = @Schema(type = "string", format = "uuid")) @PathVariable String id,
        @Parameter(schema = @Schema(type = "string", format = "uuid")) @PathVariable String messageId,
        @Valid @RequestBody EditMessageRequest request) { … }
```

Parse hyphenated UUIDs with `ConversationIds.parse(value, field)` after body validation. Wrap only
`id` in `ConversationId`. Return `INVALID_FORMAT` on the named field. Keep the existing typed overload.
`ChatOpenApiConfiguration` documents `404 ORGANIZATION_NOT_FOUND, CONVERSATION_NOT_FOUND or MESSAGE_NOT_FOUND` on both
`{messageId}` paths and `403 FORBIDDEN`. Document `409 MESSAGE_DELETED` only on PATCH.

### Step 5.5 — Tests

`MessageEditIT`:

| Test | Checks |
| --- | --- |
| `CHT-14: the sender edits their message` | 200 with the new text, `version` 2, `editedAt` at or after `createdAt`, the same `seq`. History, preview (including version) and owner SQL agree. `last_seq`, `last_message_at` and both unread counts are unchanged. |
| `CHT-14: each edit adds one to the version` | Three edits give version 4. `editedAt` never decreases. |
| `CHT-14: the same text changes nothing` | 200 with the stored message, version and `editedAt` unchanged, no event (Q7 c). |
| `CHT-14: the text rules of a send apply` | Blank, missing and 10,001 code points: 400 on `text`. 10,000 emoji pass. CRLF becomes LF, controls go, spacing stays. |
| `CHT-14: only the sender can edit` | The peer, also as Admin: 403 `FORBIDDEN` with the detail. In a `ChatRows` group the creator gets 403 on a member's message (PRD 8.1). A SYSTEM row (owner SQL): 403. Nothing changes. |
| `CHT-14: a deleted message cannot be edited` | Owner SQL tombstone in this PR, real delete from PR 6: 409 `MESSAGE_DELETED`. |
| Error order (Q9) | A denied organization request with a malformed message ID consumes no token. Exhausted quota returns 429 before body or message ID validation. For another sender’s tombstone expect 403 before 409. |
| Message lookup | Random `messageId`, a message of another conversation of the caller and a message of another organization: 404 `MESSAGE_NOT_FOUND`, the same body as a random ID. Malformed `messageId`: 400 on `messageId`. |
| Visibility | Non-participant Member and Owner with a real message ID: the same 404 `CONVERSATION_NOT_FOUND` as a random conversation. A sender whose group row ENDED cannot edit their old message: 404 (Q10 b). Former organization member: 403. |
| `CHT-12: the sender can still edit after the peer left` | 200. The event lists only the sender (Q7 g, Q14 a). |
| `CHT-14: a send retry returns the edited message` | The original `clientMessageId` returns 200 with the edited text and version 2. |
| `CHT-13: edits use the send limit` | One send and nine edits with different texts in one second, then another send: 429 (Q11 b). |

`MessageChangeConcurrencyIT` (extends `HighQuotaSendFixture`):

| Test | Checks |
| --- | --- |
| `CHT-14: parallel edits get distinct versions` | Hold the conversation row as in `SendConcurrencyIT`. Ten edits with different texts wait. Release. Versions 2–11 each appear once. The final body is the text of version 11. Ten `MessageEdited` with distinct versions. |
| Exit against edit, both orders | Sender removal or leave commits first: 403, nothing changes. Edit holds the shared organization lock: removal waits (`pg_blocking_pids`) until the edit commits, then completes. Repeat with rollback. |
| Send and edit together | Sends and edits in one conversation serialize. Sequence numbers stay 1…n without gaps. |

`ChatEventsModuleIT`: one `MessageEdited` per real edit. Nothing for the same text, 403, 404 or 409.
`ChatLogPrivacyIT`: edit with a canary text, a 400, a 403 and a 409 at production INFO and local DEBUG. The canary
never appears.
`EditMessageRequestTests` (Docker-free): normalization and `toString()`.

### Step 5.6 — Isolation (F14)

- `Resource.A_MESSAGE("MESSAGE_NOT_FOUND")`.
- `TenantWorld`: keep the ID of Ahmed's Acme canary message (`resourcesA`). Gus sends one message in the Globex DM
  (`resourcesB`).
- `ConversationWorld.message(Kind)`. `ChatConversationWorld` returns Olivia's canary message.
  `ConversationIsolationEngine.byId` adds `messageId` when the operation has it. The "missing" request keeps the real
  message ID and uses a random conversation ID.

```java
tenant("PATCH /v1/orgs/{orgId}/conversations/{id}/messages/{messageId}")
        .resource("id", A_CONVERSATION)
        .resource("messageId", A_MESSAGE)
        .body(Map.of("text", "Intruder")),

new ById("PATCH /v1/orgs/{orgId}/conversations/{id}/messages/{messageId}", Set.of(Kind.DIRECT),
        Map.of("text", "Intruder")),
```

P4 and P5 then check both substitutions: an Acme conversation under Globex gives `CONVERSATION_NOT_FOUND`, an Acme
message in the Globex DM gives `MESSAGE_NOT_FOUND`. Each matches the response for a random ID.

Proof:

```bash
make openapi
DOCKER_HOST=tcp://127.0.0.1:9 make test
make it T=MessageEditIT,MessageChangeConcurrencyIT,ChatEventsModuleIT,ChatLogPrivacyIT,IsolationSuitesIT,ConversationIsolationEngineIT,OpenApiContractIT
```

---

## PR 6 — Delete (CHT-15, CHT-21)

### Step 6.1 — Service (Q8)

```java
@Transactional(isolation = Isolation.READ_COMMITTED)
public MessageView delete(OrgId org, UserId caller, ConversationId id, UUID messageId) {
    var target = lockOwnMessage(org, caller, id, messageId);          // the same checks as edit (Q10)
    if (target.message().deletedAt() != null) return target.message();                         // Q8 c
    var deleted = messages.delete(org, id, messageId, caller);
    events.publishEvent(new MessageDeleted(deleted.id(), id, org, deleted.seq(), deleted.version(),
            recipients.of(org, target.participants(), caller), deleted.deletedAt()));
    return deleted;
}
```

### Step 6.2 — Repository

```sql
-- Q8 b, d. The text goes in the same statement that marks the deletion (V14 check, F8).
update chat.message
   set body = null, version = version + 1,
       deleted_at = greatest(clock_timestamp(), created_at, coalesce(edited_at, created_at))
 where org_id = :org and conversation_id = :id and id = :messageId
   and kind = 'USER' and sender_id = :caller and deleted_at is null
returning <COLUMNS>
```

The row, `seq`, `sender_id` and `client_msg_id` stay (CHT-21, Q8 e).

### Step 6.3 — Controller

```java
@Operation(description = "Deletes the text of your own message. The message keeps its place. "
        + "Apps show \"This message was deleted\" when deletedAt is set.")
@RateLimited("message-send")                                       // Q11 b
@RequiresPermission(Permission.CHAT_USE)
@DeleteMapping("/v1/orgs/{orgId}/conversations/{id}/messages/{messageId}")
MessageResponse delete(…) { … }                                    // 200 with the tombstone (Q8 a)
```

### Step 6.4 — Tests

`MessageDeleteIT`:

| Test | Checks |
| --- | --- |
| `CHT-15: the sender deletes their message and no text is left` | 200 with `text` null, `deletedAt` set and `version` 2. As `lalo_owner`: `body IS NULL`, and no row in `chat.message` contains the canary. No row in `modulith.event_publication` contains it. History shows the tombstone at the same `seq`. The preview shows version 2, null `text`, `textTruncated: false` and `deletedAt`. |
| `CHT-15: a send retry returns the deleted message without text` | The original `clientMessageId` returns 200 with `text` null (TRD 9.2). |
| `CHT-15: a repeated delete changes nothing` | 200 with the same tombstone and version. No event (Q8 c). |
| `CHT-15: an edited message keeps its edit time when deleted` | Edit, then delete: version 3, `editedAt` kept, `deletedAt` at or after it (Q8 d). |
| `CHT-15: only the sender can delete` | Peer: 403. SYSTEM row: 403. Nothing changes. |
| `CHT-13: deletes share the same limit` | One send, eight edits and one delete in a single interval. A repeated delete gets 429 with `Retry-After`. After refill it returns the same tombstone. |
| `CHT-21: a deleted message keeps its place` | Sequence numbers stay gap-free. `lastSeq` and unread counts do not change. A later send gets the next number. |
| Errors and visibility | The same cases as `MessageEditIT`: 404 `MESSAGE_NOT_FOUND`, 404 `CONVERSATION_NOT_FOUND`, 403 for a former organization member, 400 on `messageId`. A delete after the DM peer left: 200 (Q8 f). |

`MessageChangeConcurrencyIT` adds: a delete waiting behind an edit ends with version 3 and no text; an edit waiting
behind a delete gets 409; ten parallel deletes give one 200 with version 2 and nine 200 with the same tombstone, and
one `MessageDeleted`. Repeat the exit races from PR 5 for delete. Check rollback and an event with
only the sender after peer exit.

`ChatEventsModuleIT`: one `MessageDeleted` per real delete, none for a repeat. `ChatLogPrivacyIT`: delete paths.
`ChatSchemaIT` already proves that `lalo_app` has no DELETE on Chat tables (CHT-21). Keep that check.

### Step 6.5 — Isolation and request collection

```java
tenant("DELETE /v1/orgs/{orgId}/conversations/{id}/messages/{messageId}")
        .resource("id", A_CONVERSATION)
        .resource("messageId", A_MESSAGE),

new ById("DELETE /v1/orgs/{orgId}/conversations/{id}/messages/{messageId}", Set.of(Kind.DIRECT), null),
```

`dev/http/direct-messages.http` gains "Edit your message" and "Delete your message" with a `messageId` variable.

Proof:

```bash
make openapi
make it T=MessageDeleteIT,MessageEditIT,MessageChangeConcurrencyIT,ChatEventsModuleIT,ChatLogPrivacyIT,ChatSchemaIT,IsolationSuitesIT,OpenApiContractIT
```

---

## PR 7 — Handoff, documents and acceptance

### Step 7.1 — Platform handoff

New section "Chat lists, read state, edit and delete (milestone 12)":

| Setting | Value | Scope |
| --- | --- | --- |
| Shared rate limits | Sends, edits and deletes share `message-send` in Valkey (10/s and 300/min per user). During a Valkey outage each instance applies the full limits locally, so the effective limit grows with the replica count (TRD 9.6). Alert on `lalo.ratelimit.fallback`. | All environments |
| Edge routing and logs | Route PUT and PATCH with JSON bodies and DELETE without a body under `/v1/orgs/{orgId}/conversations/…`. Keep request bodies and query strings out of gateway logs, because edited text travels in PATCH bodies. | All environments |
| Backups and deleted text | Old versions may persist until vacuum, in unfinished publications until completion and in WAL and backups until expiry. Keep 30 days of PITR and 12 monthly copies (TRD 7.6, Q12). Record this for the PRD Q7 legal review. | All environments |

### Step 7.2 — Documents

- AGENTS.md Chat section: final milestone 12 rules. Guide: milestone 12 status and links to the reports.
- TRD §14.9: check any list, read, edit or delete examples against the final commands.
- `make docs`: compare the Chat components with the C4 model. The model already gives list and read state to the
  Conversation Service and edit and delete to the Message Service.
- README: nothing new unless `make help` changes.

### Step 7.3 — Acceptance and reports

Run the [final acceptance check](#final-acceptance-check) and write one report per PR below.

---

## Final acceptance check

**Data loss warning.** `make reset` deletes local volumes. Use a disposable Compose project with its own ports, as in
milestone 11, if your local data matters.

```bash
make format && git status --short          # no changes
DOCKER_HOST=tcp://127.0.0.1:9 make test    # unit, architecture and catalog tests
make verify                                # all tests; under 15 minutes (QA-13)
make isolation                             # tenant and conversation suites with the new cases
make reset && make up && make run          # WARNING: deletes all local data
# In another shell:
make seed && make seed                     # the second run prints "nothing to do"
MEHMET=$(make -s token USER=mehmet); INES=$(make -s token USER=ines); AHMED=$(make -s token USER=ahmed)
ACME=$(curl -s -H "Authorization: Bearer $MEHMET" localhost:8080/v1/orgs | jq -r '.items[] | select(.slug=="acme-design") | .id')
INES_ID=$(curl -s -H "Authorization: Bearer $INES" localhost:8080/v1/me | jq -r .userId)
DM=$(curl -s -X POST -H "Authorization: Bearer $MEHMET" -H 'Content-Type: application/json' \
  -d "{\"userId\":\"$INES_ID\"}" "localhost:8080/v1/orgs/$ACME/conversations/direct" | jq -r .id)
MSG=$(curl -s -X POST -H "Authorization: Bearer $MEHMET" -H 'Content-Type: application/json' \
  -d "{\"clientMessageId\":\"$(uuidgen)\",\"text\":\"Welcome again!\"}" \
  "localhost:8080/v1/orgs/$ACME/conversations/$DM/messages" | jq -r .id)

# CHT-10: Ines sees the DM first with one unread message and the preview.
curl -s -H "Authorization: Bearer $INES" "localhost:8080/v1/orgs/$ACME/conversations?limit=3" \
  | jq -c '.items[0] | {unreadCount, preview: .lastMessage.text, peer: .otherUser.status}'
# CHT-11 and F3 step 6: Ines reads the DM.
LAST=$(curl -s -H "Authorization: Bearer $INES" "localhost:8080/v1/orgs/$ACME/conversations/$DM" | jq .lastSeq)
curl -s -X PUT -H "Authorization: Bearer $INES" -H 'Content-Type: application/json' -d "{\"lastReadSeq\":$LAST}" \
  "localhost:8080/v1/orgs/$ACME/conversations/$DM/read" | jq -c '{lastReadSeq, unreadCount}'     # unreadCount 0
# CHT-14: Mehmet edits. CHT-15: Mehmet deletes.
curl -s -X PATCH -H "Authorization: Bearer $MEHMET" -H 'Content-Type: application/json' -d '{"text":"Welcome, Ines!"}' \
  "localhost:8080/v1/orgs/$ACME/conversations/$DM/messages/$MSG" | jq -c '{version, edited: (.editedAt != null)}'
curl -s -X PATCH -H "Authorization: Bearer $INES" -H 'Content-Type: application/json' -d '{"text":"Not mine"}' \
  "localhost:8080/v1/orgs/$ACME/conversations/$DM/messages/$MSG" | jq -c '{status, code}'     # 403 FORBIDDEN
curl -s -X DELETE -H "Authorization: Bearer $MEHMET" \
  "localhost:8080/v1/orgs/$ACME/conversations/$DM/messages/$MSG" | jq -c '{text, version, deleted: (.deletedAt != null)}'
docker compose exec postgres psql postgresql://lalo_app:local-app@localhost/lalo -qAt \
  -c "begin; set local lalo.org_id = '$ACME'; select body is null, version from chat.message where id = '$MSG'; commit;"   # t|3
# CHT-13: eleven sends at once from one user. Edits and deletes above use the same bucket (Q11 b), so wait first.
sleep 2
{ for i in $(seq 1 11); do
    curl -s -o /dev/null -w '%{http_code}\n' -X POST -H "Authorization: Bearer $MEHMET" -H 'Content-Type: application/json' \
      -d "{\"clientMessageId\":\"$(uuidgen)\",\"text\":\"Burst $i\"}" "localhost:8080/v1/orgs/$ACME/conversations/$DM/messages" &
  done; wait; } | sort | uniq -c                                                       # 10 × 201, 1 × 429
# NFR-10: Ahmed is not in the DM.
curl -s -X PUT -H "Authorization: Bearer $AHMED" -H 'Content-Type: application/json' -d '{"lastReadSeq":1}' \
  "localhost:8080/v1/orgs/$ACME/conversations/$DM/read" | jq -c '{status, code}'      # 404 CONVERSATION_NOT_FOUND
docker compose exec postgres psql -U postgres -d lalo \
  -c "select count(*) from modulith.event_publication where completion_date is null"   # 0 (no listeners yet)
```

## Deliverable → test

| Deliverable | Test |
| --- | --- |
| List sorted by `last_message_at`, newest first, with cursor paging | `ConversationListIT`, `ConversationPositionTests` |
| Preview of the last message | `ConversationSummaryIT`, `ConversationListIT`, `PreviewTextTests` |
| Unread count = `last_seq − last_read_seq` | `ConversationSummaryIT`, `ConversationListIT`, `ReadStateIT` |
| The other person of a DM, "Removed member" | `ConversationSummaryIT`, `ConversationListIT` |
| `kind` filter | `ConversationListIT` |
| Read state only moves forward; `ConversationRead` | `ReadStateIT`, `ChatEventsModuleIT` |
| No response shows another participant's `lastReadSeq` | `ConversationSummaryIT`, `ConversationListIT`, `ReadStateIT`, `ConversationResponseSchemaTests` |
| Only the sender edits or deletes, under the conversation lock | `MessageEditIT`, `MessageDeleteIT`, `MessageChangeConcurrencyIT` |
| Edit adds 1 to `version`; `MessageEdited` | `MessageEditIT`, `MessageChangeConcurrencyIT`, `ChatEventsModuleIT` |
| Delete sets `body` NULL and `deleted_at`; `MessageDeleted`; no text left | `MessageDeleteIT`, `ChatEventsModuleIT`, `ChatLogPrivacyIT` |
| "edited" and "This message was deleted" in API data | `MessageEditIT`, `MessageDeleteIT`, `ConversationSummaryIT` |
| 429 `RATE_LIMITED` on the 11th message in a second | `SendRateLimitIT`; `BucketRateLimiterTests` (300/min) |
| F3 step 6 over REST | `DirectMessageFlowIT`, `dev/http/direct-messages.http`, final acceptance check |
| Isolation cases for the four operations | `TenantIsolationCatalogTests`, `IsolationSuitesIT` |
| `make seed` twice with the limit on | PR 1 proof, final acceptance check |

## Requirement → test

| Requirement | Tests (name or display name contains the ID) |
| --- | --- |
| CHT-10 | `ConversationListIT`, `ConversationSummaryIT` |
| CHT-11 | `ReadStateIT`, `ConversationListIT`, `ConversationSummaryIT`, `DirectMessageFlowIT` (F3 step 6). Other devices: milestone 13. |
| CHT-12 | `ConversationSummaryIT`, `ReadStateIT`, `MessageEditIT` (peer exit) |
| CHT-13 | `SendRateLimitIT`, `MessageEditIT` and `MessageDeleteIT` (Q11 b), `BucketRateLimiterTests` |
| CHT-14 | `MessageEditIT`, `MessageChangeConcurrencyIT`, `ChatEventsModuleIT`. Real-time part: milestone 13. |
| CHT-15 | `MessageDeleteIT`, `MessageChangeConcurrencyIT`, `ChatEventsModuleIT`. Search part: milestone 16. |
| CHT-21 | `MessageDeleteIT`, `ChatSchemaIT` |
| ORG-09 (message label) | `ConversationSummaryIT`, `ConversationListIT` |
| NFR-10 | `IsolationSuitesIT`, the visibility rows of each new IT |
| NFR-11 | `ChatLogPrivacyIT`, `ChatEventsTests`, `EditMessageRequestTests` |
| F3 step 6 | `DirectMessageFlowIT` |

## Checks pending at planning time

These notes describe the pre-implementation baseline. See [Reports](#reports) for results.

- **Build:** not run. The plan follows the code at `e2c2977`.
- **Spring list binding (F3):** confirm in PR 1 that the full override replaces both limits and nothing else.
- **Bucket4j windows (F2):** confirm in PR 1 that 11 parallel sends give exactly one 429 on a slow laptop. If not,
  record the timings and propose another approach.
- **Isolation pace:** confirm in PR 1 that no real-token actor sends more than ten messages per second in the suites.
- **PostgreSQL 18:** check with `EXPLAIN` in PR 2 that the preview join reads one partition by primary key, and in
  PR 3 that the list uses `conversation_member_active_user_idx`.
- **JDK 25 `BreakIterator` (Q3 b):** confirm extended grapheme clusters for ZWJ sequences, flags and skin tones in
  `PreviewTextTests`.
- **Cursor precision (Q5 c):** confirm that `Instant` keeps microseconds through `JsonCursorCodec`.
- **springdoc:** confirm that the enum query parameter, PUT and PATCH bodies and the DELETE 200 body appear correctly.
- **oasdiff:** confirm that new response properties and operations are not breaking. A later `DELETED` status value
  (Q2 c) should be a warning, not an error.
- **`make verify` time:** the new ITs add about one to two minutes to the 5 min 27 s of milestone 11.

---

## Design decisions

PR 0 recorded these decisions on 15 December 2026. The uncertainty markers refer to TRD 0.3.15 and PRD 0.3.

**Q1 — Conversation response fields.** **TRD unclear.** TRD 9.2 says to add "`unreadCount`, preview and the other
person's display name or 'Removed member' in 12" but gives no field names or shapes.
(a) One schema, `ConversationResponse`, for list items, detail, DM open and the read response.
(b) Add `unreadCount`, `lastMessage` (Q3) and `otherUser` (Q2). Keep `otherUserId` because `/v1` changes are
additive (TRD 9.1), even though it repeats `otherUser.userId`.
(c) Group fields (`name`, `creatorId`, `memberCount`) stay in milestone 14 (TRD 9.2). In 12 a GROUP item has null
`otherUser`.
Alternative: a smaller schema for list items only.

Recommendation: (a)–(c).

**Answer.** Use (a)–(c). One `ConversationResponse` lets an app replace a list item with the result of
opening, fetching or marking a conversation read. Keep all seven existing fields. Add `unreadCount`,
`lastMessage` and `otherUser`. Both peer fields are null for groups. Add group metadata in 14.

**Q2 — "Removed member".** **PRD unclear.** ORG-09 says old messages stay visible "with the label 'Removed member'".
TRD 9.2 says "the other person's display name or 'Removed member'". It is not clear whether the label replaces the
name or appears next to it, whether it also applies to people who left (ORG-10), and whether the API sends English
text or a flag.
(a) `otherUser` is `{userId, displayName, status}`. `status` is `ACTIVE` or `REMOVED`. For `REMOVED`, `displayName`
is null, so the label replaces the name. Apps translate the label. This also keeps former members' names away from
Members, who cannot list former members (ORG-07).
(b) LEFT and REMOVED both show as `REMOVED`.
(c) Milestone 20 adds `DELETED` ("Deleted user" wins, USR-06). Document now that clients must accept new values.
(d) History items keep only `senderId` in 12. In a DM the conversation's `otherUser` labels every message of the other
person. Milestone 14 adds names for senders and system events in history together (TRD 9.3). Alternative: add a
`people` list (user ID, name, status) to each history page now.

Recommendation: (a)–(d).

**Answer.** Use (a)–(d). Keep the peer ID. Resolve active peers and their current names in batches
through `MemberDirectory` in one consistent snapshot per GET. A LEFT or REMOVED peer has status `REMOVED` and a null name. Apps show
“Removed member” in place of the name, including for earlier DM messages matched by `senderId`.
Keep history unchanged in 12. Add group sender labels in 14. Accept new status values so that
`DELETED` can take precedence in 20 without exposing a former name.

**Q3 — Last message preview.** **TRD unclear.** TRD and PRD say "preview" only. A full message has up to 10,000 code
points, so 100 full items could reach about 4 MB.
(a) A separate schema `MessagePreview`: `id`, `seq`, `kind`, `senderId`, `text`, `textTruncated`, `createdAt`,
`editedAt`, `deletedAt`.
(b) Cut `text` at the last grapheme boundary within 200 code points, so an emoji or accent is never split. Add no
ellipsis. Set `textTruncated`.
(c) A deleted last message has `text` null and `deletedAt` set. Apps show "This message was deleted". The list does
not fall back to an older message. A SYSTEM last message (from 14) has `text` null. Milestone 14 adds its `system`
object.
(d) `lastMessage` is null before the first message.
Alternatives: the full `MessageResponse`; another length; a plain cut by code points.

Recommendation: (a)–(d) with 200 code points.

**Answer.** Use (a)–(d) and include `version` so clients can ignore old updates to the preview.
Take the longest complete grapheme prefix of at most 200 code points. Set `textTruncated` only
when text was omitted. Add no ellipsis. Use null for an absent preview. Keep a deleted or SYSTEM
message in place with null text and `textTruncated: false`. Use `deletedAt` for the deletion label,
even when `editedAt` is set. Add structured SYSTEM data in 14.

**Q4 — Order and a moving sort key.** **TRD unclear.**
(a) TRD 7.3 orders by `last_message_at DESC NULLS LAST, id DESC`, the same as `ConversationAccess`. A DM without
messages comes last, even right after it was opened on another device. Alternative: order by
`coalesce(last_message_at, created_at)`, so a new empty DM comes first. This changes TRD 7.3 and the cursor.
(b) Every send changes the sort key. Keyset paging never returns a conversation twice, because the time only grows.
But a conversation that gets a message while an app pages moves above the cursor and is missing from later pages.
Proposal: accept and document this. Apps load the first page again after a reconnect (TRD 8.4) and apply real-time
events (13). A snapshot time in the cursor would not help, because it would also hide the moved conversation.

Recommendation: (a) as the TRD says, (b) document it.

**Answer.** Keep (a) and (b). Use `last_message_at DESC NULLS LAST, id DESC`. Only new messages
move the sort key. A conversation that moves above the cursor can be missed during a traversal.
Merge by conversation ID, refresh from page one on reconnect and apply live events from 13.
Edits and deletes refresh the preview in place.

**Q5 — Cursor.** **TRD unclear.** TRD 9.1 leaves the position to each list. Invitations reject a cursor of another
organization. Members and audit accept the position in the new scope.
(a) Position: version 1, sort `lastMessageAtDesc`, `orgId`, `kind` (`ALL`, `DIRECT` or `GROUP`), `hasMessages`,
`lastMessageAt` and `id`. `JsonCursorCodec` rejects nulls (F6), so a conversation without messages uses
`hasMessages: false` and the epoch.
(b) A cursor of another organization or another `kind` gives `400 VALIDATION_FAILED` on `cursor` with
`INVALID_FORMAT`, as for invitations.
(c) Keep microsecond precision.
Alternative: accept the position in the current scope, as members and audit do.

Recommendation: (a)–(c).

**Answer.** Use (a)–(c). Encode the last returned row, preserving database microseconds. The
`hasMessages` flag distinguishes an empty conversation from a real epoch timestamp. Reject invalid
positions and changes of organization or kind with `400 VALIDATION_FAILED` on `cursor`
(`INVALID_FORMAT`). Reapply the caller’s active participation on every page. An unsigned position
never grants access.

**Q6 — Mark as read.** **TRD unclear.** TRD 9.2 says only "Set `lastReadSeq`".
(a) Body `{"lastReadSeq": n}`, a required 64-bit integer of 0 or more. Other values give 400 on `lastReadSeq`
(`NOT_NULL`, `MIN`, `INVALID_FORMAT`).
(b) A value above `lastSeq` stores `lastSeq`. Alternative: reject it with a new 409 or 422 code.
(c) A value at or below the stored one returns 200 with the current state. No write and no event.
(d) 200 with the caller's `ConversationResponse` (Q1). Alternative: 204.
(e) Publish `ConversationRead` only when the stored value moves forward.
(f) One conditional update of the caller's own member row, joined to the ACTIVE conversation. No conversation lock
and no organization lock: TRD 6.4 does not list read state as a conversation write, and nobody else sees it.
Parallel devices wait for each other on the member row.
(g) No rate limit. Allowed in a DM after the other person left (CHT-12 keeps reading possible).
(h) Sends keep moving the sender's own read state without `ConversationRead`. From 13 the sender's other devices get
`MessagePosted` and can treat their own message as read.

Recommendation: (a)–(h).

**Answer.** Use (a)–(e), (g) and (h). For (f), use the existing send lock order before the conditional
member update. A DM membership survives organization exit and the 200 response contains a preview.
Locking only the member row could let a revoked caller change state and receive text after a wait.
In one scoped READ COMMITTED transaction lock the ACTIVE conversation, call
`ChatWriteAccess.lockAndCheck` and require active participation. Store
`max(current, min(requested, lastSeq))` only on advance. Return the caller’s summary on every
success. Only a real PUT advance publishes `ConversationRead`, only for the reader. A send advances
the sender through `MessagePosted`. No message quota applies to PUT. Measure contention in 13.

**Q7 — Edit.** **PRD unclear** (CHT-14 gives no rules beyond the label).
(a) `PATCH …/messages/{messageId}` with `{"text": …}`. The same normalization and limits as a send (TRD 12.7, CHT-04).
(b) 200 with the full `MessageResponse`.
(c) The same normalized text returns 200 with the stored message. No version, `editedAt` or event change.
(d) No time limit.
(e) `editedAt` never moves backwards and is never before `createdAt`.
(f) An edit changes neither `lastSeq`, `lastMessageAt`, list order nor unread counts.
(g) Allowed in a DM after the other person left. CHT-12 blocks new messages only. Alternative: 409
`PARTICIPANT_NOT_ACTIVE` for edits too.
(h) A retry of the original send returns the current, edited message (TRD 8.3).

Recommendation: (a)–(h).

**Answer.** Use (a)–(h). Allow an active sender to edit a live USER message without a deadline,
even after a DM peer exits. Normalize exactly as on send. Equal text returns the stored message
unchanged. Otherwise increment the version once, set a nondecreasing database edit time and publish
one `MessageEdited`. Return 200 with the full current message, including on a later send retry.
Preserve sequence, conversation ordering and read positions.

**Q8 — Delete.** **TRD unclear.**
(a) 200 with the tombstone (`text` null, `deletedAt`, new `version`). Alternative: 204 with no body.
(b) A delete also adds 1 to `version`. TRD 6.5 puts `version` in `MessageDeleted` but does not say that it changes.
Search (16) uses `version` as the external document version, and apps need it to order `message.updated` and
`message.deleted` (13).
(c) A repeated delete returns 200 with the same tombstone. No change and no event.
(d) Keep `editedAt`. `deletedAt` follows the same never-backwards rule as `editedAt`.
(e) The row, `seq`, `senderId` and `clientMessageId` stay (CHT-21). A send retry returns the tombstone (TRD 9.2).
(f) Allowed in a DM after the other person left.

Recommendation: (a)–(f).

**Answer.** Use (a)–(f). The first delete clears the body, increments the version and sets
`deletedAt` at or after creation and any edit in one update. Keep `editedAt`, IDs, sequence and
read state. Publish one body-free `MessageDeleted`. A repeat and a send retry return the same
200 tombstone. A higher version lets devices and Search reject older edits. Peer exit does not
block deletion.

**Q9 — Errors on the message routes.** **TRD unclear** (TRD 9.5 has no message codes).

| Situation | Proposal |
| --- | --- |
| Malformed `messageId` | `400 VALIDATION_FAILED` on `messageId` with `INVALID_FORMAT` |
| Missing, foreign, closed or inaccessible conversation | `404 CONVERSATION_NOT_FOUND`, also with a real message ID |
| Message not in this conversation (unknown, another conversation, another organization) | New `404 MESSAGE_NOT_FOUND`, "We could not find this message." |
| Another participant's message, or a SYSTEM message | `403 FORBIDDEN`, detail "You can only change your own messages." No new 403 code. |
| Edit of a deleted message | New `409 MESSAGE_DELETED`, "This message was deleted." |

Original proposed order (corrected below) was path 400, organization 404 or 403, 429, body 400, conversation 404, message 404, 403, 409.
Alternatives: 404 `MESSAGE_NOT_FOUND` for other people's messages (hiding them, although the caller can read them in
history); 404 for deleted messages.

Recommendation: the table.

**Answer.** Use the table, with the §9.1 request order. After authentication validate `orgId` and
check organization access, then charge the quota before body validation and handler parsing of
`id` and `messageId`. For valid input follow Q10. Hide the conversation before looking up the
message. A wrong conversation or organization for the message gives `MESSAGE_NOT_FOUND` inside
a visible conversation. Check USER ownership before deleted state. Only the sender’s PATCH of
a tombstone gives `MESSAGE_DELETED`. DELETE returns the tombstone.

**Q10 — Write path for edit and delete.** **Suggestion.** TRD 6.4 puts edit and delete under the conversation lock.
TRD 8.3 adds the shared organization lock and the fresh `CHAT_USE` check for sends only.
(a) Use the send order for edit and delete: lock the conversation, `ChatWriteAccess.lockAndCheck`, require active
participation (404), then check the message. An organization exit then waits for an edit, or the edit sees the exit.
(b) Consequence: a sender who left a group, or left or was removed from the organization, can no longer edit or delete
their old messages. GRP-08 and ORG-09 keep those messages visible to the others. Please confirm this is acceptable
for privacy under CHT-15. Alternative: let former participants delete their own messages. That needs a new
visibility rule next to "lost participation gives 404".

Recommendation: (a), and accept (b).

**Answer.** Use (a) and (b). Serialize both operations with sends, group changes and organization
exits. Recheck `CHAT_USE` after both waits and require current participation before lookup, even
on repeats. An ended group participant gets 404 and a former organization member gets 403. Neither
can change past messages. This preserves the history promised to remaining participants by
GRP-08 and ORG-09. No special deletion route survives access loss.

**Q11 — Rate limit for edit and delete.** **Suggestion.** TRD 9.6 limits sends only. Each edit and delete also fans
out to all participants (13) and changes the search index (16).
(a) Sends only, as the TRD says.
(b) Edits and deletes share the `message-send` bucket. One bucket, no new setting. Change the TRD 9.6 row.
(c) A new policy `message-change` with its own limits.
With (b) the edit concurrency test uses the higher test quota (Step 1.4).

Recommendation: (b).

**Answer.** Choose (b). Send, edit and delete share one `message-send` bucket per user across
organizations (10/s and 300/min). All three can trigger delivery and indexing. Charge each
attempt that reaches the limiter, including retries, no-ops and later validation failures.
Return `429 RATE_LIMITED` with `Retry-After`. Keep production defaults for quota tests and
raise both limits only in the two concurrency suites.

**Q12 — "No text left after delete".** **PRD unclear.** CHT-15 says Lalo "removes the text from storage". Milestone 12
proves the live row, history, preview, send retry, events, publication rows and logs. The text can still exist in:
(a) old row versions until vacuum, in WAL and in backups (30 days of PITR and 12 monthly copies, TRD 7.6);
(b) unfinished publication rows of `MessagePosted` or `MessageEdited` once listeners exist (13, 16);
(c) the search index until `MessageDeleted` is processed (16).
Proposal: accept (a) and record it in the handoff for P5 and the PRD Q7 legal review. Handle (b) and (c) with version
checks in 13 and 16. Alternative for (a): shorter backup retention, decided in P5.

Recommendation: as proposed.

**Answer.** Apply CHT-15 to the live message and all subsequent reads of committed state. Verify
the row, history, preview, retries, deletion event, publication table and logs in 12. Earlier
events may carry text until their listeners complete in 13 and 16. Preserve registry retries.
Use versions to prevent stale delivery from restoring deleted content and test search removal
in 16. Old row versions, WAL and backups can retain text. Keep 30 days of PITR and 12 monthly
copies. Record these limits in the PR 7 handoff for P5 and the open PRD Q7 legal review.

**Q13 — Seed.** **TRD unclear.**
(a) With `message-send` on, `seed.sh` stops at the first 429 (F5). Proposal: for sends only, wait for `Retry-After` and
repeat the same request up to five times. Alternative: pause 100 ms after each send.
(b) TRD 14.8 says "Add read state in 12". I read this as the F3 proof (`DirectMessageFlowIT` and the request
collection), not as seed writes. Because senders take turns, each DM already leaves one unread message for its first
person. Alternative: mark some conversations read in the seed.

Recommendation: (a) wait and repeat, (b) no read-state writes in the seed.

**Answer.** Use (a) and (b). Only a seed send that gets 429 waits for `Retry-After`. Retry the
identical request with the same `clientMessageId` at most five times after the initial attempt.
Fail on exhaustion. Other routes still stop on 429. Keep the three alternating DMs and their
natural read positions. Prove explicit PUT with real tokens and the HTTP collection for F3 step 6.

**Q14 — Event contents.** **TRD unclear.**
(a) `participantIds` of `MessageEdited` and `MessageDeleted`: active participants read under the conversation lock,
filtered through `MemberDirectory.activeMembers` for DMs and groups, in user ID order, with the sender. A DM peer who
left is not listed. The same helper serves group sends.
(b) Record checks: `seq` at least 1, `version` at least 2 for both events, `lastReadSeq` at least 0, immutable lists,
body redacted in `toString()`.
(c) Publish `MessageEdited` and `MessageDeleted` only for a real change, and `ConversationRead` only for a forward move.
(d) No listener in 12, so no publication rows. Realtime subscribes in 13 and Search in 16.

Recommendation: (a)–(d).

**Answer.** Use (a)–(d). Publish the §6.5 records inside the business transaction only for real
changes. Rollback cancels delivery. For edit and delete intersect ordered ACTIVE participants with active organization
members under both locks, including the sender and excluding exited peers. Copy the list, reject
nulls, require positive sequence and version ≥ 2, and redact edited text. A read carries only
the reader’s nonnegative position and routing IDs. No production listener or Chat publication row
in 12. Realtime consumes all three in 13. Search consumes only message changes in 16.

## Reports

### PR 0 — Design decisions, 15 December 2026

Answered [Q1–Q14](#design-decisions) and aligned the plan, AGENTS.md, the development guide
and [TRD 0.3.16](TRD-changelog.md#0316--2026-12-15). Checked the existing Chat locks, directory
queries, cursor codec, interceptor order, quota configuration, V14 and local seed behavior.
Verified one answer per question, the new Markdown links and shell example syntax. Earlier
changelog entries and accepted ADRs are unchanged. Git ignores all five documents locally.
PR 0 was documentation only. Implementation and acceptance followed in PRs 1–7.

### PR 1 — Limit sends and define chat change events, 15 December 2026

Added immutable events, message errors, send throttling and bounded seed retries. Only SendConcurrencyIT raises its quota. `make openapi` passed after formatting. Docker-free `make test` passed 350 tests. The Step 1.6 `make it` selection expanded to all Chat ITs passed 221 tests including isolation and contract checks. `bash dev/seed/test-retry.sh` passed both six-attempt cases. `make up`, `make run` and two `make seed` runs succeeded in the disposable lalom12proof project. All three DMs reported nothing to do on repeat.

### PR 2 — Show private unread counts and message previews, 15 December 2026

Detail and DM open now share the newest message, grapheme-safe preview and active peer lookup. GET uses a repeatable snapshot. `make openapi` and Docker-free `make test` passed (352 tests). Updated the old post-exit assertion to expect a removed peer with no name. All 108 Step 2.5 integration tests then passed, including a concurrent exit during name lookup and OpenAPI compatibility.

### PR 3 — Page active conversations by latest message, 15 December 2026

Added list and both isolation cases. Reused CursorQuery for size and limit validation with a separate kind parameter. `make openapi`, Docker-free `make test` (353) and the Step 3.7 integration selection (106) passed. Pages of 1, 50 and 100 returned the same 120 IDs. `EXPLAIN (ANALYZE, BUFFERS)` as lalo_app with 1,000 temporary groups, rolled back after measurement, showed `Limit (actual time=4.556..4.562 rows=51 loops=1)`, `Sort Method: top-N heapsort Memory: 38kB`, `Nested Loop Left Join` over 1,000 rows and `Execution Time: 4.848 ms`. This local fixture had no message bodies.

### PR 4 — Advance private conversation read state, 15 December 2026

Added PUT read, strict integer validation, the event, isolation cases and HTTP collection. `make openapi`, Docker-free `make test` (353) and the Step 4.7 selection (116) passed after retrying a transient missing class file during compilation. Scenario verified one event per advance. Twenty competing reads kept the highest value. Exit and group participation races passed. With real tokens Ines went from one unread to zero and Mehmet’s list stayed unchanged.

### PR 5 — Edit sender messages under conversation locks, 15 December 2026

Added PATCH, scoped lookup, versioned updates, recipient filtering and both isolation cases. The live isolation suite now executes the list case added to the catalog in PR 3. The earlier probe tests covered the listing engine independently. Explicitly documented PATCH 200 after checking the generated schema. `make openapi`, Docker-free `make test` (354) and the Step 5.6 selection (132) passed. Ten contending edits produced versions 2–11. Exit, rollback, message substitution, quota, Scenario and INFO/DEBUG privacy checks passed.

### PR 6 — Delete message text and preserve sequence history, 15 December 2026

DELETE clears live text and advances the version once. Added both catalog cases and HTTP requests. `make openapi`, Docker-free `make test` (354) and the Step 6.5 integration selection (200) passed. Ten parallel deletes produced one event. Both edit/delete orders, exit races, repeated requests, mixed quotas and the schema grants passed. The canary was absent from live messages, publication rows and captured logs. History, retry and preview kept the tombstone.

### PR 7 — Complete milestone 12 acceptance and handoff, 15 December 2026

Completed local acceptance on Java 25 with the Maven cache in offline mode. The handoff records the Valkey fallback, edge routing and log privacy, and the retention of deleted text in backups and pending publications. TRD §14.9 contains no conflicting milestone 12 request examples. No TRD change or migration was needed.

The generated Chat canvas references AccessPolicy, MemberDirectory, CursorCodec and UuidV7. The module diagram matches the C4 dependencies on Identity, Organizations and Shared. The C4 Conversation Service covers ConversationList and ReadStateService. The Message Service covers MessageChangeService. Realtime and Search consumers remain scheduled for milestones 13 and 16.

Acceptance found two contract issues. Spring accepted blank and padded kind values, and the two optional summary objects had non-null references. The controller now requires an exact kind and OpenAPI explicitly allows null for both objects. Real requests with blank, padded, lowercase and repeated kinds returned 400 INVALID_FORMAT. The first standalone isolation run also exposed three probes that hit the production quota. The fixture now pauses before another burst of ten writes by the same actor. It never retries a failed probe or raises the limit.

| Command or check | Result |
| --- | --- |
| `make format && git status --short` | Clean before the PR 7 edits. Formatting ran again after the corrections. |
| `make openapi` and targeted list and contract checks | Passed. 25 operations, all eight Chat operations in both catalogs, 200 responses and Retry-After headers on all three message writes. No breaking changes reported by oasdiff. |
| `DOCKER_HOST=tcp://127.0.0.1:9 make test` | 354 passed. |
| `make isolation` | 7 unit and 125 integration tests passed after pacing. |
| `make docs` | 1 passed. Generated and checked the module canvas and diagrams. |
| `make verify` | 354 unit and architecture tests and 892 integration tests passed in 5 min 17 s with zero failures, errors or skips. This meets QA-13. |
| PostgreSQL plans as lalo_app | Detail used one message partition through message_p01_pkey (one row, one loop). The 1,000-group list used conversation_member_active_user_idx. See PR 3 for timings. |
| `make reset && make up && make run` | All services started in the disposable lalom12proof project. V1–V14 applied. |
| `make seed && make seed` | Second run reported nothing to do. Three DMs, 120 messages total, 40 in each. |
| Real-token list and PUT read | Ines saw an ACTIVE peer and one unread message with the expected preview. Reading to 41 returned zero unread. |
| PATCH and DELETE | Mehmet edited to version 2. Ines received 403 FORBIDDEN. Mehmet deleted to version 3 with null text. Scoped SQL returned t and 3. |
| Burst and visibility | Ten 201 responses and one 429. Ahmed received 404 CONVERSATION_NOT_FOUND on PUT read. |
| Publications and cleanup | Zero incomplete publications. Stopped the temporary backend and removed only the disposable project and its volumes. |
