# Lalo backend

**Git rule for coding agents.** You may run `git status`, `git add`, `git commit`, `git checkout`, `git branch`. Do not run
`git push` or `git pull`. Do not edit `.gitignore`.

Lalo is a self-hosted team messaging service. Phase 1 provides a backend API for accounts, organizations, invitations,
real-time text DMs, private groups (up to 100 members), and search for people and messages within an organization. **Use
simple English for all user-facing text**, including emails, error titles and system
messages. [PRD §1](docs/PRD-v3.md#1-summary) · [Phase 1 scope](docs/PRD-v3.md#3-goals-and-non-goals) · [NFR-15](docs/PRD-v3.md#10-non-functional-requirements-product-level)

One Maven application runs Java 25, Spring Boot 4.2 and Spring Modulith 2.2 with PostgreSQL 18, Keycloak 26.8,
OpenSearch 3.6 and Valkey 9. [Architecture decisions](docs/adrs/) · [TRD notes](docs/trd/) · [C4 model](docs/lalo-workspace-v3.dsl)

Whenever you change [the TRD](docs/TRD-v3.md), update its revision and date and add a dated entry to the
[TRD changelog](docs/TRD-changelog.md) in the same change. Record the affected sections, the reason and any
compatibility or rollout impact. Keep earlier entries and accepted ADRs intact.

## Module boundaries

Root package `com.lalo`: app-wide wiring only (configuration, platform jobs), package-private, no business logic. Modules never depend on it.
Jobs live in the module that owns their work, or in the root package when they operate on the platform itself.
The root package owns the ShedLock job that checks for failed Modulith publications every minute.
[TRD §6.5](docs/TRD-v3.md#65-event-catalog)

Planned modules live under `com.lalo`. A bare dependency grants access to the top-level API. `module :: name` grants
access to that named interface. [TRD §§6.1–6.2](docs/TRD-v3.md#62-allowed-dependencies)

| Module (schema)            | Owns                                                                       | Allowed dependencies                                                                                     |
|----------------------------|----------------------------------------------------------------------------|----------------------------------------------------------------------------------------------------------|
| `identity` (`iam`)         | Authentication, account links, organization permissions, audit             | `shared`                                                                                                 |
| `organizations` (`org`)    | Profiles, organizations, memberships, roles, invitations, verified domains | `identity`, `identity :: spi`, `identity :: events`, `shared`                                            |
| `chat` (`chat`)            | DMs, groups, group rights, messages, sequence numbers and read state       | `identity`, `organizations`, `organizations :: events`, `shared`                                         |
| `search` (`search`)        | People and message search, indexing and rebuilds                           | `identity`, `organizations`, `organizations :: events`, `chat`, `chat :: events`, `shared`               |
| `realtime`                 | WebSocket tickets, connections and delivery to devices                     | `identity`, `identity :: events`, `organizations`, `organizations :: events`, `chat :: events`, `shared` |
| `notifications` (`notify`) | Email templates and delivery                                               | `identity`, `organizations`, `organizations :: events`, `shared`                                         |
| `shared`                   | IDs, paging, errors, validation and common web infrastructure               | None                                                                                                     |

- Put reusable contracts in `com.lalo.shared` and their wiring in `shared.internal.*`. Shared has no JDBC access or
  dependencies on other Lalo modules. Keep authentication in Identity and resource checks in the owning module.
- Keep implementation in `internal`, package-private where possible. New dependencies need an `allowedDependencies`
  update and review by the supplying module’s owner. Organizations implements Identity’s `MembershipProvider` SPI to
  avoid a cycle.
- Call other modules synchronously for queries. Request changes through immutable records in `events` and evolve them
  only by adding compatible fields. Allow exactly two synchronous write APIs with `Propagation.MANDATORY`.
  Identity’s `SecurityAuditLog.append` joins the business transaction. Organizations’ `InvitationLinks.issueLink`
  joins the Notifications listener transaction. Only `AccountProvisioned` has a synchronous listener.
  [TRD §4.4](docs/TRD-v3.md#44-rules-for-module-code)
- Run `ApplicationModules.verify()` for cycles, internal access and undeclared dependencies. Check schema ownership with
  ArchUnit and SQL review, tenant reads and DTO-only controllers with ArchUnit, and permissions with mapping and
  group-policy matrix tests. Compare Modulith `Documenter` output with the C4
  model. [TRD §6.6](docs/TRD-v3.md#66-rules-checked-in-the-build)

## Events and listeners

Delivery is **at least once**. A stale delivery can run alongside its retry. Follow
[ADR-007](docs/adrs/ADR-007.md) and [TRD §6.5](docs/TRD-v3.md#65-event-catalog).

- Publish with `ApplicationEventPublisher` inside the business transaction. Each asynchronous listener gets a
  registry row. Its own database writes and deletion of that row commit together.
- Give every async listener a unique, stable `@ApplicationModuleListener(id = "<module>.<purpose>")`, for example
  `search.index-message`. Check the prefix and uniqueness with ArchUnit. Preserve listener IDs and fully qualified
  event class names. For a replacement, deploy both readers first. Keep the old class and handler until old writers
  stop, outstanding rows drain and rollback is safe.
- Make the effect idempotent in the owning module. Insert a unique operation key with `ON CONFLICT DO NOTHING`
  and apply the change only when the insert wins, or set an absolute value only if the version is newer. Protect
  each separately committed step. Set Chat’s organization scope from the event in each transaction.
- External calls can succeed before a rollback. Use a stable operation ID and receiver-side deduplication or
  version checks where supported. A unique email log key alone cannot prevent duplicates after an SMTP success
  followed by a crash. Test repeated and concurrent delivery, including a failure after an external call.
- Let failures propagate for retry. Skip completed or obsolete work only when there is nothing left to do.
  Never retry in a loop. Exclude secrets from events and redact sensitive fields in `toString()`. Log a failed
  async invocation once through the exception handler, with safe frames and no payload or exception text.
- Keep scheduling, the retry job and registry metrics in `com.lalo`. Use the database clock for ShedLock.
  The lease covers dispatch only. Retry failures older than one minute from original publication in batches
  of up to 500. Check for stale work every minute with a five-minute threshold. Never abandon automatically.
  Keep `DefaultEventPublicationRegistry` at WARN. Monitor `lalo.events.failed`, `lalo.events.outstanding.age` and
  `lalo.events.attempts.max` ([TRD §15.2](docs/TRD-v3.md#152-key-metrics)).
- Use a separate bounded listener executor with at most 64 active listeners per instance. Never wait for a slot
  or run work on a thread that is committing. Add `@Async("listenerExecutor")` to each void
  `@ApplicationModuleListener` method. Monitor `lalo.events.rejected` and test recovery. Review the two workers,
  500 queue slots and six Hikari connections together ([TQ-07](docs/TRD-v3.md#182-open-technical-questions)).

## Accounts and profiles

Follow [TRD §8.1](docs/TRD-v3.md#81-sign-in-and-first-api-call) and [§12.2](docs/TRD-v3.md#122-token-validation-in-the-backend)
for every end-user bearer route. Keep public routes, WebSocket ticket upgrades and operators separate.

- Identity owns the decoder and converter. Pin RS256, `lalo-api` and 30 s skew. Check the exact `lalo` issuer,
  signature, subject, `exp`, `iat`, optional `nbf` and payload `typ = Bearer`. Validate the header separately.
  Use the configured internal JWKS endpoint with 1 s connect and 2 s read timeouts.
- Invalid tokens or absent, blank or malformed email give `401 UNAUTHENTICATED`. Require boolean
  `email_verified = true` or return `403 EMAIL_NOT_VERIFIED` before any account lookup or write. Reject
  `DISABLED` links with 401 before changes.
- Resolve `(issuer, subject)` once during authentication. Only the winning insert publishes `AccountProvisioned`.
  Organizations creates the profile synchronously in that transaction. Roll back both rows on failure.
  Only a first-profile `user_profile_email_key` collision gives `409 PROFILE_EMAIL_CONFLICT`. Never merge by
  email. Test a waiting caller after commit and rollback. Enforce the single synchronous handler with ArchUnit.
- Under the link lock, advance `email_token_iat` on newer tokens. Reject older or tied conflicting addresses
  with 401. Only a verified case-insensitive change increments `email_version` and publishes `AccountEmailChanged`.
  Apply only newer versions in `organizations.apply-email-change`. Propagate conflicts for retry
  ([TR-13](docs/TRD-v3.md#181-risks)). Test token order and delivery order separately. Update `last_seen_at`
  at most hourly with a conditional database-time update.
- Expose `CurrentUser` through Identity. Use its verified email for invitations. `LaloAuthentication` keeps
  the JWT and implements Shared’s `UserPrincipal`. Use its Lalo UUID for user buckets and request summaries
  without a second lookup. Missing user ID gives 401 for a user bucket. Idempotency still uses issuer and subject.
- Organizations owns [`/v1/me`](docs/TRD-v3.md#92-endpoints-phase-1). Return profile data, including the
  asynchronously updated email. PATCH changes only names, time zone and locale. Ignore null, absent and unknown
  fields. Use single-line names of 1–100 code points and `@NullOrNotBlank`. Keep email changes in Keycloak.
  From milestone 8 include the same active `memberships` array on GET and PATCH, ordered by join time
  then organization ID ascending. Add versioned `UserProfileChanged` with Search in milestone 16.

## Organizations and members

Follow the [milestone 8 decisions](docs/m8_prs.md#design-decisions) and
[TRD §9.2](docs/TRD-v3.md#92-endpoints-phase-1) for the API shapes, filters and errors.

- Create the organization and its active Owner in one transaction. Require a single-line name of 1–100
  code points and an explicit slug. Trim spaces, fold only ASCII A–Z and require 3–40 characters matching
  `^[a-z0-9]+(-[a-z0-9]+)*$`. Map only `organization_slug_key` conflicts to `409 SLUG_TAKEN`.
  Normalize descriptions as multiline text up to 500 code points. Blank clears the description.
  Ignore omitted, null and unknown PATCH fields. Preserve `updated_at` on a no-op.
- Use `@Idempotent` on creation. Before replaying a 201 require a valid stored `/v1/orgs/{id}` Location
  and check current `ORG_READ` on that ID. Apply `org-create` after replay handling (10/hour per user).
  Use `@NotIdempotent` on leave. A repeat while LEFT gives `403 NOT_A_MEMBER`.
- For writes to existing organizations or memberships first lock the active organization row with
  `FOR NO KEY UPDATE`. At READ COMMITTED recheck base access in a separate statement after the wait.
  Keep this lock through commit or rollback, including during account deletion. Never lock a Chat
  conversation in that transaction. Group cleanup runs after commit.
  Check changed slugs and privileged removal targets before applying state rules. Preserve one active
  Owner, including on self-demotion and leave. Reject authorized self-removal with Shared’s
  `409 CANNOT_REMOVE_SELF`. Use `404 MEMBER_NOT_FOUND` for inactive or missing targets.
  [TRD §8.8](docs/TRD-v3.md#88-remove-a-member-from-the-organization-with-groups)
- Reuse the same lock for invitation acceptance and direct add. Revalidate authority, then call internal
  `join` in the same transaction. Count only ACTIVE memberships against `lalo.organizations.max-members`
  (default 10,000, minimum 1). Lowering it never evicts anyone. Reuse ended rows and reset end fields.
- Publish `OrganizationCreated` and `MemberJoined` for the creator. Use Organizations event enums for
  roles and removal reasons. Emit membership events only on real transitions. Audit creation, slug
  changes, role changes, removal and leave atomically. Use a matching ORGANIZATION target and empty
  details for the first two. Keep names, descriptions and slugs out of logs.
- Keep `MemberDirectory` scoped to active organizations. Limit batches to 1,000 distinct IDs. Only
  display names include former members. Stream active members by user ID in pages of 500.
  Keep directory data internal and redact personal fields. [TRD §6.4](docs/TRD-v3.md#64-module-details)
- Test the real HTTP permission matrix, immediate revocation, replay, audit rollback, Scenario events
  and concurrent changes to the last Owner and last available place. Prove F1 with a real token.

## Invitations and email

Follow the [milestone 9 decisions](docs/m9_prs.md#design-decisions), [TRD §8.2](docs/TRD-v3.md#82-invitation-create-and-accept)
and [§9.2](docs/TRD-v3.md#92-endpoints-phase-1) for states, responses and retries.

- Validate 1–50 entries before deduplication and one MEMBER or ADMIN role. Reject controls and non-ASCII
  before lowercasing ([§12.7](docs/TRD-v3.md#127-input-validation-and-abuse-protection)). Reject the whole
  batch for invalid input. Return one result per normalized address in first-seen order. Skip active profile
  addresses and live pending invitations without changing roles. Page by `createdAt DESC, id DESC` and
  filter by effective status.
- Lock the active organization, recheck access, then lock any target by organization and ID.
  Require `MEMBER_INVITE` to create and `INVITATION_MANAGE` to list, resend or revoke.
  Only Owners can create or resend ADMIN invitations. Check `ADMIN_INVITE` before state rules and
  recheck applicable permissions on `@Idempotent` invite and resend replays. Either manager can revoke.
- Reject invites at member capacity. Pending invitations reserve no places. Under lock count new rows
  of every status over a rolling 24 hours per organization. Set `lalo.organizations.max-invitations-per-day`
  to 500 by default, minimum 1. Exclude skips, resends and retries. For 429 wait until the entire batch
  fits. Return 422 if the batch alone exceeds the cap ([§9.6](docs/TRD-v3.md#96-rate-limits)).
- Use database time after lock waits. Allow five sends including creation, five minutes apart. Expire
  168 hours after creation or a deliberate resend. Report elapsed PENDING as EXPIRED. Mark it EXPIRED before replacing
  it. Only stored PENDING can be renewed. Increment `send_number` and clear the hash at resend commit.
  Audit creation, resend, revoke and acceptance atomically with the invitation ID and offered role.
  Publish `InvitationCreated`, `InvitationResent` and `InvitationRevoked` without addresses or secrets.
- Generate 32 secure random bytes. Store only SHA-256 of those bytes. Use canonical unpadded base64url
  in `<lalo.invitations.link-base>#<token>`. Require HTTPS outside local development. Only initial hash
  resolution may omit `OrgId`. Use `@NotTenantScoped` with an ORG-05/06 reason. Require an ACTIVE organization. Omit `instance`
  and use `Cache-Control: no-store` on both token routes. Exclude raw paths from logs and traces.
- Only `GET /v1/invitations/{token}` bypasses bearer processing for invitations. Ignore credentials and
  charge `invitation-preview` (30/min per IP) before validation. Return only `organizationName`, `inviterName`
  and `expiresAt`. On authenticated accept lock the organization then recheck the locked invitation by
  hash. Compare verified `CurrentUser.email` ignoring case. Use `403 INVITATION_EMAIL_MISMATCH`.
  Call `join` without changing an active role. Accept uses `@NotIdempotent`. Only the same active account
  may repeat for current detail. Never rejoin, audit or publish on repeat.
- In `notifications.send-invitation` and `notifications.resend-invitation` claim `invitation:<id>:<sendNumber>`
  before calling `issueLink`. Start at send 1. Reclaim FAILED only. Commit the hash, SENT or SKIPPED
  and publication completion together. Record failures best effort after rollback without replacing
  terminal rows. Propagate for retry. A crash after SMTP acceptance can produce two emails. Use a fresh
  Message-ID for each different link. Test concurrent delivery and both failure windows.
- Send simple English plain text. Require authenticated STARTTLS and hostname checks outside local and
  test Mailpit. Keep mail health off. Monitor `lalo.email.sent` and `lalo.email.failed`. Test F2 with
  Keycloak and Mailpit and run local `make seed` twice from milestone 9 PR 7. Record relay and link
  settings in the handoff.

## Chat and direct messages

Follow the [milestone 11 decisions](docs/m11_prs.md#design-decisions),
[milestone 12 decisions](docs/m12_prs.md#design-decisions),
[TRD §8.3](docs/TRD-v3.md#83-send-a-message-dm-or-group) and [REST contracts](docs/TRD-v3.md#92-endpoints-phase-1).

- Require `CHAT_USE` on all eight routes in milestones 11–12. Use `@NotIdempotent` with a
  reason for both POSTs. For DM open, send, PUT read, edit and delete use one READ COMMITTED
  write transaction. Except on open, first lock the ACTIVE conversation by organization and
  ID with `FOR UPDATE`. For all five operations call
  `MemberDirectory.lockActiveOrganization` and recheck `CHAT_USE` in a fresh statement.
  Organizations uses `FOR SHARE` on the ACTIVE organization in the caller’s transaction
  (`Propagation.MANDATORY`). Hold all locks through commit or rollback. Never upgrade the
  shared lock. Avoid `FOR KEY SHARE` because it lets §8.8 membership changes proceed.
- On DM open, check for an existing conversation before checking the peer.
  Order DM pairs with SQL `least` and `greatest`. Return an existing visible DM even after peer exit.
  Reject self with 400 on `userId` (`SELF`). For a new pair check `MemberDirectory.isActiveMember`.
  Give all ineligible targets the same `422 NOT_ACTIVE_MEMBERS` without IDs. Only the winning
  insert creates both ACTIVE MEMBER rows and publishes `ConversationCreated`. Return 201 with
  `Location` or 200 for an existing DM. After a conflict read again in a fresh statement.
- On send read active participants in SQL user ID order under both locks.
  Require the sender before looking up `(conversation_id, sender_id, client_msg_id)`.
  Return the current stored message with 200 even if valid retry text differs. Change nothing.
  Only a new DM send checks the peer. An inactive peer gives `409 PARTICIPANT_NOT_ACTIVE`.
- For new group sends filter the ordered recipients through `MemberDirectory.activeMembers`
  under both locks. Exclude exited users even before group cleanup runs. In milestone 14 check
  group creation and additions under the same shared organization lock. For an existing
  conversation always take its lock first.
- Allocate `seq` and a nondecreasing database time under the lock (§8.3). Store that time on the
  conversation and message. Advance only the sender’s read state. Publish `MessagePosted` with
  the immutable participant list, including the sender. Return 201 with the full message.
  Neither send response has `Location` or `Idempotent-Replayed`.
- Use uppercase kinds. Scope detail and every history page to active participation. Use exclusive
  bounds and return `items` and `hasMore`. Descend unless `afterSeq` is present. For a gap, advance
  `afterSeq` and keep `beforeSeq` fixed. History never marks messages read. Return only the caller’s
  read state on conversation detail. Keep read positions out of message responses (CHT-11).
- Callers authorize organization access before [`ConversationAccess`](docs/TRD-v3.md#64-module-details).
  Require ACTIVE conversation and participation. Cap only the ordered ID list at 10,000.
  Redact message text and group names in `toString()`, errors and logs.
- Race sends against removal and leave for sender and peer in both lock orders. Prove an exit
  waits after the final check and both transactions release locks on commit and rollback.
  Test concurrent opens, 50 sends for 1–50, parallel retries and both events with Scenario.
  Cover all four operations in both catalogs, including the `/userId` body probe and Chat
  snapshots. Use a separate SQL group fixture for 404 after lost
  participation and real-token organization removal for 403.
- Exercise F3 steps 1–4 with real tokens in `DirectMessageFlowIT` and
  [the local request collection](dev/http/direct-messages.http). Use the active member list until
  search in milestone 17. On a clean disposable stack run `make seed` twice. Expect three DMs with
  40 messages each after both runs. See the [milestone 11 reports](docs/m11_prs.md#reports).

### Conversation list, read state, edit and delete (milestone 12)

- Reuse `ConversationResponse` on list, detail, DM open and PUT read. Keep `otherUserId`.
  Add `otherUser`, `lastMessage` and `unreadCount = lastSeq − lastReadSeq`. Batch DM peer IDs
  through `MemberDirectory.activeMembers` and fetch names only for active peers. Use a single
  read-only REPEATABLE READ snapshot per GET detail or list page. Return LEFT
  and REMOVED peers as `REMOVED` with null name. Both peer fields are null for groups.
- Page ACTIVE conversations for the ACTIVE caller by `last_message_at DESC NULLS LAST, id DESC`.
  Use the [§9.2 cursor](docs/TRD-v3.md#92-endpoints-phase-1) with microseconds, a presence
  flag and epoch for empty conversations. Reject another organization or kind. Reapply access
  on every page. Preview the latest sequence with its version, cutting at a grapheme boundary
  within 200 code points. Set `textTruncated` only for omitted text. Never skip a tombstone.
- After both locks and a fresh `CHAT_USE` check require active participation even for repeats.
  PUT read takes a nonnegative 64-bit integer, clamps to `lastSeq` and updates only the caller
  on advance. Return 200 with the current summary. Only a real PUT advance publishes
  `ConversationRead`. Only the reader’s devices receive it. A send uses `MessagePosted` alone.
- For PATCH and DELETE look up the message by organization, conversation and message ID.
  Use `404 MESSAGE_NOT_FOUND` inside a visible conversation. Require the USER sender or give
  `403 FORBIDDEN` before checking deleted state. Editing a tombstone gives `409 MESSAGE_DELETED`.
  Allow both changes after DM peer exit. Never allow a former participant to change history.
- Apply send text rules to edits. Equal text and repeated deletes return 200 unchanged.
  Each real change adds one to `version`, uses nondecreasing database time and publishes one
  `MessageEdited` or body-free `MessageDeleted` in the transaction. Clear `body` and set
  `deleted_at` together. Keep `edited_at`, IDs, sequence, ordering and read state. Return the
  full current message or tombstone, including on send retry. Filter ordered recipients of
  both kinds through `activeMembers` under both locks. Include the sender and exclude exits.
- Share `message-send` across sends, edits and deletes (10/s and 300/min per user). Charge
  retries and no-ops before handler validation. Exclude PUT read. Raise quotas only for the two
  concurrency suites. Only seed sends retry 429 after `Retry-After`, with the same payload and
  ID, up to five retries. Seed never marks read explicitly.
- Keep all eight Chat operations in both isolation catalogs and OpenAPI. Run the live listing
  check for both the participant and outsiders. Reject blank and padded kind filters. Keep
  peer and preview objects nullable in the contract. Test exit races,
  private reads, mixed quotas, Scenario events, version ordering and deletion from live data
  ([§7.6](docs/TRD-v3.md#76-retention-and-deletion)). Prove F3 step 6 with real tokens and
  the [request collection](dev/http/direct-messages.http). See the [milestone 12 reports](docs/m12_prs.md#reports).
  Realtime starts in 13 and Search in 16. Test late delivery in both.

## Data and migrations

- Each module reads and writes only its own schema in `lalo`. Use IDs across schemas, with no cross-schema foreign keys.
  Reserve `modulith` for event publications and `platform` for platform tables. Only ShedLock’s `locked_at` and
  `lock_until` use UTC `timestamp without time zone`.
- Use `org.organization.id` as the tenant key and `org_id` on other tenant tables. Require `OrgId` on
  tenant reads. For the caller’s cross-organization list use `@NotTenantScoped` with a USR-04 reason
  and scope by authenticated user ID. Use UUIDv7 primary keys (or
  composite keys), UTC `timestamptz` and `citext` email. Soft-delete only as required by the PRD and purge after the
  grace period. [TRD §7.1](docs/TRD-v3.md#71-principles)
- Start every Chat transaction with `OrgScope.enter(orgId)` using the authorized request or event.
  Bind `set_config('lalo.org_id', ?, true)` to one transaction. Reject a switch. Unbind on suspend
  and completion, restore on resume and start `REQUIRES_NEW` unscoped. Require matching scope before
  SQL and explicit `org_id` filters and insert values. Never use `@NotTenantScoped` in Chat. Rebuild
  and purge one organization per transaction. [TRD §7.4](docs/TRD-v3.md#74-row-level-security-rls)
- **Use one Flyway version sequence across all schema folders.** Check all versions under
  `src/main/resources/db/migration/` before adding `<schema>/V<n>__<text>.sql`. Use expand-and-contract migrations. Run
  Flyway at local startup and in a production PreSync Job. Keep Modulith schema initialization off. Check the
  resolved JDBC version and compare the migrated schema with the upstream DDL on every Modulith upgrade.
  Update the reviewed version separately and never edit applied migrations.
  [TRD §7.5](docs/TRD-v3.md#75-migrations)
- Whenever you create or alter a PostgreSQL table, use `COMMENT ON TABLE`, `COMMENT ON COLUMN`,
  `COMMENT ON CONSTRAINT` and `COMMENT ON INDEX` in the same migration. Ensure the table and every column,
  constraint and index have accurate comments, including named `NOT NULL` constraints and indexes PostgreSQL
  creates for keys. Explain each object's purpose in simple English. Update comments when the meaning changes
  and add any missing comments. For applied migrations, put corrections in a new migration.
- Check all application schemas with `SchemaCommentsIT`. Exclude Flyway history. Provide `public.citext`
  before V4. For `iam.identity_link` (V4) and `org.user_profile` (V5), grant `lalo_app` only SELECT, INSERT
  and UPDATE. Both stores need `@NotTenantScoped` with a reason.
- Milestone 7 reserves V6 for `iam.security_audit_log` with PK `(id, occurred_at)` and V7 for
  `iam.keycloak_event_cursor`. Give `lalo_app` SELECT and INSERT on the audit parent only, no direct child
  privileges and only SELECT, INSERT and UPDATE on the cursor table. Test denied mutations and DDL.
- Milestone 8 reserves V8 for `org.organization` and V9 for `org.membership`. Use same-schema foreign
  keys, a unique `citext` slug with a case-sensitive format check, membership PK `(org_id, user_id)`
  and index `(user_id, status)`. Require both end fields for LEFT with the caller as actor. Grant
  `lalo_app` only SELECT, INSERT and UPDATE. [TRD §7.2](docs/TRD-v3.md#72-tables)
- Milestone 9 reserves V10 for `org.invitation` and V11 for `notify.email_log`. Grant `lalo_app`
  only SELECT, INSERT and UPDATE. Enforce one stored PENDING row per organization and address and
  unique token hashes. Require `org_id` and unique operation keys on mail rows. Omit recipient addresses,
  subjects, bodies and links. Keep only a safe exception type on failure. Retain keys until ORG-13 purge.
- Milestone 11 reserves V12–V14 for `chat.conversation`, `chat.conversation_member` and `chat.message`
  with 16 hash partitions. Use composite foreign keys on `(conversation_id, org_id)` and the
  [§7.2 checks](docs/TRD-v3.md#72-tables). Include `closed_at` and `conversation_closed_at_idx` in V12.
  Require a closing time and zero members for CLOSED groups. ACTIVE rows have no closing time.
  Milestone 14 records closure and milestone 20 adds the GRP-24 purge and parent DELETE grants.
  Enable RLS without FORCE on all 19 tables. Give non-owner
  `lalo_app` without `BYPASSRLS` only SELECT, INSERT and UPDATE on the parents. Use one `FOR ALL TO lalo_app`
  policy per parent with `org_id = nullif(current_setting('lalo.org_id', true), '')::uuid` for both
  `USING` and `WITH CHECK`. Give children no grants or policies. Copy partition comments and check
  `COMMENT ON POLICY` in `SchemaCommentsIT`. Test fresh and reused connections as `lalo_app`.
- Use only `lalo_owner`’s parameterless `iam.ensure_security_audit_partitions()` and
  `iam.drop_expired_security_audit_partitions()` for maintenance. Revoke PUBLIC execution on all audit maintenance functions.
  Grant `lalo_app` EXECUTE on those two `SECURITY DEFINER` wrappers only. Pin `search_path = pg_catalog, pg_temp`, UTC
  and a five-second lock timeout. Qualify objects, serialize maintenance, verify bounds and copy all
  comments to children. Seed last month, this month and three ahead without a default partition. Repeat
  at startup and daily at 03:17 UTC through Identity’s ShedLock job. Drop only children whose exclusive
  upper bound is at or before database time minus one year. [TRD §§7.5–7.6](docs/TRD-v3.md#75-migrations)

## API and security

- Use `/v1/` for the public API, `/v1/orgs/{orgId}` for tenant routes and `/ops/v1/` for internal operations. Use bearer
  tokens, UTF-8 JSON, `camelCase`, UUID strings and RFC 3339 UTC. Return `CursorPage` with `items` and `nextCursor`
  (explicit `null` at the end). Default `limit` to 50, allow 1–100 and always reapply access filters. Message history
  uses optional `beforeSeq` and `afterSeq` bounds with `hasMore` (§9.2). [TRD §9.1](docs/TRD-v3.md#91-conventions)
- Keep `/v1` additive. Publish `api/openapi.json` each release. Only the release process updates
  `api/released/openapi.json`. Run drift and `oasdiff` checks in `make verify`. Live docs and Swagger UI are local
  only, with document generation enabled in contract and isolation tests. Set explicit, stable, unique
  `operationId` values before the first release in milestone 21. Announce removals at least six months ahead with
  `Deprecation` and `Sunset`.
- Return RFC 9457 `application/problem+json` with stable `code`, simple English `title` and the current `traceId`.
  Omit unsafe `instance` paths. Sort validation errors by `field`, then `reason`. Never echo rejected values.
  [TRD §9.4](docs/TRD-v3.md#94-error-example)
- Malformed `orgId` → 400 `VALIDATION_FAILED` on `orgId` with `INVALID_FORMAT`. Unknown, hidden or never
  joined → 404 `ORGANIZATION_NOT_FOUND`. Left or removed → 403 `NOT_A_MEMBER`. Missing permission →
  403 `FORBIDDEN`. Return 404 for foreign resources. Missing, closed, foreign or inaccessible
  conversation → 404 `CONVERSATION_NOT_FOUND`, including former group members who still belong to the organization.
  [TRD §9.5](docs/TRD-v3.md#95-error-codes-for-conversations-and-groups)
- Put `@RequiresPermission(Permission.X)` on every application handler method at or below
  `/v1/orgs/{orgId}`. Require `orgId` on every annotated path. Check combined, composed and live mappings.
  Missing annotations or variables fail closed with 500 and one safe ERROR. At `WebOrder.PERMISSION` (100)
  validate the hyphenated UUID and call `AccessPolicy.check` before resource lookup, reservation, replay
  and rate limits. Use explicit grants for all roles. Test [the matrix](docs/TRD-v3.md#123-authorization).
- Read fresh `MembershipProvider.find(OrgId, UserId)` results for every check. Preserve LEFT and REMOVED.
  Require exactly one Organizations provider in the full application from milestone 8 PR 2. Reject
  ambiguous wiring. Only isolated Identity contexts may rely on the empty fallback. Replace Spring
  doubles with real rows. Keep counting stubs local to unit tests.
- After `ORG_READ` on the member list call `AccessPolicy.allows` for `MEMBER_DETAILS_READ`. Only a
  missing grant for an active caller returns false. Propagate visibility errors and lookup failures.
  Members see ACTIVE rows without `details`. Restrict ended filters and details to Owners and Admins.
  Document this conditional `FORBIDDEN` on the list alone. Apply the same email visibility in search
  after `SEARCH_USE`. SRC-01 permits matching by email for all active members.
- In the write transaction lock the relevant state and call `AccessPolicy.check` for `ORG_UPDATE_SLUG`,
  `ADMIN_INVITE` or `ADMIN_REMOVE` when applicable. Protect the last active Owner. Recheck secondary permissions before
  replay. Check participation and message ownership inside the service transaction. Chat
  applies `GroupPolicy` after locking the conversation. Organization roles grant no group rights. Scope queries by
  organization and message search by current conversations as well. [TRD §§12.3–12.4](docs/TRD-v3.md#123-authorization)
- Mark every POST with exactly one of `@Idempotent` or `@NotIdempotent(reason = "...")`. Require one UUID
  `Idempotency-Key` on opted-in routes. Use `clientMessageId` for sends. Never replay one-time tickets. Check permission
  before reserving a key and **recheck current resource access before any replay**. Apply rate limits after Valkey
  replay checks. Valkey keeps eligible responses for 24 hours. [TRD §9.1](docs/TRD-v3.md#91-conventions)
- Use Bucket4j with interval refill and return `429 RATE_LIMITED` with `Retry-After`. During a Valkey outage, keep REST
  available, use per-instance limits and skip Valkey deduplication. Keep database message deduplication.
  [TRD §9.6](docs/TRD-v3.md#96-rate-limits)
- Limit HTTP API bodies to 65,536 bytes before authentication. Normalize text to NFC and count Unicode code points.
  For messages use `Text.multiLine`, reject null or `String.isBlank()` and preserve all remaining spacing
  (10,000 code points maximum). Send plain UTF-8. Trim group names (1–80).
  [TRD §12.7](docs/TRD-v3.md#127-input-validation-and-abuse-protection)
- Log one request summary using the route template, trace context and validated IDs. Mask Logstash JSON and local
  plain text, including DEBUG. Exclude bodies, raw URLs, message text, group names, tokens, passwords, emails, SQL
  parameters and raw exception messages. [TRD §15.1](docs/TRD-v3.md#151-signals)
- Run personal data exports and account deletions as background jobs. Group changes use system messages.

## Security audit log

Follow [TRD §12.8](docs/TRD-v3.md#128-audit-and-privacy) for the action catalog and import rules.

- Call `SecurityAuditLog.append` with `Propagation.MANDATORY`. Use database transaction time and roll
  back the change on failure. Allow only action-specific UUIDs and enums in immutable `details` (up to
  16 camelCase keys, 200 code points per value). Reject free text, emails and secrets. Omit IP and user agent.
- Require `AUDIT_READ` for `GET /v1/orgs/{orgId}/audit-log`. Recheck access, path scope and the one-year
  cutoff on each page. Sort by `occurred_at DESC, id DESC`. Never expose global or foreign entries.
- Identity polls both Keycloak event streams every minute with ShedLock and the separate
  `lalo-backend-events` client (`realm-management/view-events` only). Record sign-ins, failed attempts
  and password changes once globally. Keep unknown attempts anonymous. Never provision or infer tenants.
  Use original event time and deduplicate by `(source_event_id, occurred_at)`. Overlap scans by five
  minutes. Advance each checkpoint only after a complete window. Keep HTTP outside transactions.
- Verify real event mappings, recovery, isolation, grants, rollback and UTC month boundaries.
  Monitor `lalo.audit.partitions.ahead`, `lalo.audit.import.lag` and `lalo.audit.import.gaps`
  ([TRD §15.2](docs/TRD-v3.md#152-key-metrics)). Record the seven-day buffer and client settings in the handoff.

## Testing and local development

Test domain rules with unit tests, architecture with Modulith and ArchUnit, and module events with
`@ApplicationModuleTest` and `Scenario`. Use Testcontainers for concurrency and full integration tests. Cover API
contracts, permission matrices, tokens, tenant isolation and conversation isolation (including former members). Use k6
for load, staging failovers for resilience, and quarterly PostgreSQL restore and search rebuild drills for
recovery. [TRD §17](docs/TRD-v3.md#17-testing-strategy)

Use Failsafe `*IT` for container tests, including module tests. Exercise HTTP with a real server on a random port.
Check log privacy at production INFO and local DEBUG. In event tests, disable the retry cron with
`lalo.events.resubmission.cron=-` and call the proxied job directly. Isolate the schedule test and close its context.
Use a controlled clock for registry tests and two application contexts sharing PostgreSQL for lock tests.
Check `make help` for available targets.

Use [TRD §12.1](docs/TRD-v3.md#121-authentication) for the realm policies. Keep end-user sessions at 7 days
idle and 30 days maximum, operators at 15 minutes idle and 8 hours maximum. Disable offline access. Require
operator MFA outside local development. Use `LINEAR` lockouts. Test the actual dev imports with
`TestImages.KEYCLOAK`, `GenericContainer` and JDK `HttpClient`. Verify token rotation and replay separately
from logout. Verify the 30-minute reset expiry setting and automate single-use reset with Mailpit in milestone 10.

Follow the [milestone 10 decisions](docs/m10_prs.md#design-decisions) and
[TRD §12.4](docs/TRD-v3.md#124-isolation-three-layers) from milestone 10.

- In the same PR as each public REST operation, add or update one `TenantIsolationCatalog` case keyed by
  `METHOD path`. Use Tenant for `orgId` paths. Give OwnData and Token a reason and a check. Map each resource
  parameter and validate required sample bodies offline. Add a `ConversationIsolationCatalog` case for a
  `conversations` segment or a `conversationId` path or query parameter. Test listings and replay after access loss.
- Check `api/openapi.json` without Docker and the suite’s own live document against the contract and MVC mappings.
  Fail on missing, stale, duplicate or invalid entries, hidden routes and application functional routes. Give
  non-REST exceptions a reason and separate test. Keep negative fixtures in isolated test contexts.
- Build two organizations through HTTP with real Keycloak tokens. Test never joined, left and removed,
  foreign IDs as Owners of one and both organizations, scoped pages and cross-organization cursors.
  Compare hidden 404s with the same caller’s missing-resource response. Check bodies, headers, both tenants’
  state, profiles, sends and pending publications. Report labels only. Tag both suites and their self-tests
  `isolation`. Keep `make verify` unfiltered. [TRD §13.5](docs/TRD-v3.md#135-delivery-pipeline)
- Share Java smoke checks with `SmokeIT` using dedicated Keycloak and Mailpit containers and both token modes.
  Register and verify two fresh accounts through normal pages without admin access or seed data. Check F1,
  F2 through membership and single-use reset. Skip F2 member search explicitly until milestone 17.
- Validate all [smoke settings](docs/TRD-v3.md#148-test-accounts-and-sample-data) before I/O. Use HTTP and
  `lalo-dev-cli` only on loopback. Staging requires approved HTTPS destinations, `lalo-smoke` with PKCE S256
  and a reserved mail domain routed to internal Mailpit. Reject production and mixed targets. Validate each
  redirect and never print secrets, addresses, bodies or links. [TRD §14.13](docs/TRD-v3.md#1413-rules-that-keep-local-settings-local)

During milestones 6–21 keep realm files in `dev/keycloak/import/`. Starting with milestone 6 PR 7, record
platform settings and secret references in `docs/platform-handoff.md`. Mark each setting “all environments”,
“local only” or “staging only”. The file is ignored locally. Hand over the reviewed copy at milestone 21 for P3.

Keep local service addresses on loopback. Check issuer, JWKS and Keycloak client server URLs as well as
Valkey hosts, URLs and nodes in `LocalProfileGuard`. Include `spring.mail.host` and `lalo.invitations.link-base`.
Report only the setting name in errors. [TRD §14.13](docs/TRD-v3.md#1413-rules-that-keep-local-settings-local)

| Make target                       | Purpose                                                                                                               |
|-----------------------------------|-----------------------------------------------------------------------------------------------------------------------|
| `make help`                       | List targets.                                                                                                         |
| `make up`, then `make run`        | Wait for Compose services, then start the backend with the local profile.                                             |
| `make ps`, `make logs`            | Check service status or follow logs. Use `make logs S=keycloak` for one service.                                      |
| `make token USER=mehmet`          | Print a local access token.                                                                                           |
| `make down`, `make reset`         | Stop services. `down` keeps volumes. **`reset` deletes all local Compose data.**                                      |
| `make test`                       | Run unit and architecture tests without Docker.                                                                        |
| `make verify`                     | Run the full suite including module, integration and contract checks as they land.                                    |
| `make isolation`                  | Run tagged isolation tests with Docker (from milestone 10 PR 2).                                                     |
| `make smoke`                      | Check F1, F2 through membership and password reset on a running stack (from milestone 10 PR 5).                       |
| `make it T=ProblemDetailsIT`      | Run one Failsafe test class.                                                                                          |
| `make openapi`                    | Regenerate the current contract only.                                                                                 |
| `make docs`                       | Generate Modulith diagrams and canvases in `target/spring-modulith-docs`.                                            |
| `make test-ps`, `make test-clean` | List Testcontainers containers or remove them all.                                                                    |
| `make format`                     | Format the code (Spotless, Palantir Java Format)                                                                      |

[Makefile](Makefile) · [Local setup and troubleshooting (TRD §14)](docs/TRD-v3.md#14-local-development-environment)
