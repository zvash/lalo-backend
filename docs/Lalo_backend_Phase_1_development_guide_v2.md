# Lalo backend: Phase 1 development guide (v2)

Dec 13, 2026 · @Siavash · Replaces [v1](Lalo_backend_Phase_1_development_guide.md) of Dec 10, 2026 · Updated Dec 15, 2026
for PRD 0.3 and TRD 0.3.16

## What changed from v1

- Milestones 1–4 are done and merged.
- Milestone 5 (delivery pipeline and first deployment) is postponed. All platform engineering and DevOps work now
  comes **after** the product works and passes its tests on the local environment.
- The guide has two parts:
  - **Part A: product backend (milestones 6–21).** Every deliverable is proven on a developer computer, with
    `make verify` or with the local stack (`make reset && make up && make run`). Part A needs no CI, no Kubernetes
    and no staging.
  - **Part B: platform and beta (milestones P1–P6).** The former milestone 5, plus every staging, load-test,
    observability-platform, backup and release task from v1. Part B starts when milestone 21 (the product-ready gate)
    passes.
- Milestones 6–21 keep their numbers, so the milestone references in the TRD and in `docs/m3_prs.md` and
  `docs/m4_prs.md` still point to the right work. Their scope changes where v1 needed CI, staging or realm code:
  milestones 6, 10, 13, 15, 17, 18, 19, 20 and 21.
- All prompts follow TRD revisions 0.3.1 to 0.3.4, for example `ORGANIZATION_NOT_FOUND` and `NOT_A_MEMBER`, the
  access check before an idempotent replay, the rate-limit policies that milestone 3 already configured, and the
  listener rules of milestone 4.
- **15 December 2026:** PRD 0.3 answers open questions Q1–Q10 (Q7 stays open, Q11 is new). USR-06 and USR-07
  are now Must, and the new Must GRP-24 purges closed groups. Milestone 20 builds these three as required items before
  its Should items, and milestone 21 needs them. Milestones 12, 14 and 16 and the open questions below carry the
  other answers. See the [TRD changelog 0.3.12](TRD-changelog.md).
- A new file, `docs/platform-handoff.md`, collects everything that the platform phase must provide. Milestone 6
  creates it, and every later milestone adds to it.
- Prompts ask the agent to write its plan to `docs/m<N>_prs.md`, as in milestones 2–4. For the full
  ADR-019, ADR-020 and ADR-021 records see [TRD §19](TRD-v3.md#19-architecture-decision-records-adrs).
  [ADR-019](adrs/ADR-019.md) and [ADR-021](adrs/ADR-021.md) also have standalone files.

## How to use this guide

1. Pick the next milestone whose dependencies are merged (see **At a glance**).
2. Open a coding agent session in the root of `lalo-backend`. The agent reads `AGENTS.md` and the code.
3. Copy the milestone's prompt, replace the text in `<angle brackets>`, and send it. The agent reads the code and the
   named TRD and PRD sections. Then it writes a plan to `docs/m<N>_prs.md` with the same parts as
   [`docs/m4_prs.md`](m4_prs.md): deliverable, baseline, where the code goes, PR order, numbered steps, deliverable →
   test, and open questions. It stops and waits for you.
4. Answer the open questions in the plan file. When an answer changes the design, update the TRD in the same pull
   request: a new revision and date in the TRD, and a dated entry in [`TRD-changelog.md`](TRD-changelog.md)
   (see `AGENTS.md`).
5. Work through the plan step by step, in small pull requests. Ask the agent to do or explain one step at a time.
   Review every line: you own the code, not the agent. Add a short report for each pull request to the plan file.
6. When the deliverable passes, update `dev/seed/seed.sh`, `dev/http/*.http`, `docs/platform-handoff.md` and any docs
   that the milestone changed. Set the plan status to "done".

The prompts name the exact TRD and PRD sections. When the plan and the TRD disagree, the TRD wins, unless the team
agrees on a change and records it (an ADR, or a TRD edit with a changelog entry, in the same pull request).

## At a glance

| # | Milestone | Part | Depends on | Status |
|---|---|---|---|---|
| 1 | Project knowledge in the repository | Foundation | — | Done |
| 2 | Module skeleton and build rules | Foundation | 1 | Done |
| 3 | API conventions and cross-cutting web features | Foundation | 2 | Done |
| 4 | Event infrastructure | Foundation | 2 | Done |
| 5 | Delivery pipeline and first deployment | — | — | Postponed: now P1–P3 |
| 6 | From token to user profile | A: Identity and organizations | 3, 4 | [Done](m6_prs.md#reports) |
| 7 | Authorization and security audit log | A: Identity and organizations | 6 | [Done locally, 14 December 2026](m7_prs.md#reports) |
| 8 | Organizations and members | A: Identity and organizations | 7 | [Done locally, 14 December 2026](m8_prs.md#reports) |
| 9 | Invitations and email | A: Identity and organizations | 8 | [Done locally, 14 December 2026](m9_prs.md#reports) |
| 10 | Isolation suites and local M1 acceptance | A: Identity and organizations | 9 | [Complete, 14 December 2026](m10_prs.md#reports) |
| 11 | Chat storage and direct messages over REST | A: Direct conversations | 8, 10 | [Complete locally, 15 December 2026](m11_prs.md#pr-7--handoff-documents-and-acceptance-15-december-2026) |
| 12 | Conversation list, read state, edit and delete | A: Direct conversations | 11 | [Complete locally, 15 December 2026](m12_prs.md#reports) |
| 13 | Real-time delivery | A: Direct conversations | 12 | |
| 14 | Groups core | A: Groups | 12 | |
| 15 | Groups in real time, and leaving the organization | A: Groups | 13, 14 | |
| 16 | Search indexing | A: Search | 8, 12 | |
| 17 | Member and message search | A: Search | 14, 16 | |
| 18 | Operations API and account lifecycle | A: Hardening | 13, 16 | |
| 19 | Observability and production settings in the application | A: Hardening | 15, 17 | |
| 20 | Data lifecycle and Should items | A: Hardening | Required items: 15, 18. Should items: per item | |
| 21 | Product-ready gate | A: Hardening | 6–19, the required items of 20 and the chosen Should items | |
| P1 | Operations cluster, secrets and delivery tools | B: Platform and beta | 21 | |
| P2 | CI pipeline and signed image | B: Platform and beta | P1 | |
| P3 | Dev and staging environments | B: Platform and beta | P2 | |
| P4 | Observability platform | B: Platform and beta | P3 | |
| P5 | Backups and recovery | B: Platform and beta | P3 | |
| P6 | Beta readiness and production launch | B: Platform and beta | P4, P5 | |

```mermaid
flowchart LR
    subgraph F["Foundation (done)"]
        M1["1 Knowledge"] --> M2["2 Modules"]
        M2 --> M3["3 API conventions"]
        M2 --> M4["4 Events"]
    end
    subgraph A["Part A: product backend, proven locally"]
        M6["6 Token to profile"] --> M7["7 Authorization and audit"]
        M7 --> M8["8 Organizations"]
        M8 --> M9["9 Invitations"]
        M9 --> M10["10 Isolation and M1 acceptance"]
        M10 --> M11["11 DMs over REST"]
        M11 --> M12["12 List, read, edit, delete"]
        M12 --> M13["13 Real-time"]
        M12 --> M14["14 Groups core"]
        M13 --> M15["15 Groups in real time"]
        M14 --> M15
        M12 --> M16["16 Search indexing"]
        M14 --> M17["17 Search"]
        M16 --> M17
        M13 --> M18["18 Operations API"]
        M16 --> M18
        M15 --> M19["19 Observability in the app"]
        M17 --> M19
        M18 --> M21["21 Product-ready gate"]
        M19 --> M21
        M15 --> M20["20 Data lifecycle and Should items"]
        M18 --> M20
        M20 --> M21
    end
    subgraph B["Part B: platform and beta"]
        P1["P1 Ops cluster, secrets, tools"] --> P2["P2 CI and image"]
        P2 --> P3["P3 Dev and staging"]
        P3 --> P4["P4 Observability platform"]
        P3 --> P5["P5 Backups and recovery"]
        P4 --> P6["P6 Beta and launch"]
        P5 --> P6
    end
    M3 --> M6
    M4 --> M6
    M8 --> M11
    M8 --> M16
    M21 --> P1
```

**Order for one back-end engineer (TC-03):** 6 → 7 → 8 → 9 → 10 → 11 → 12 → 13 → 14 → 15 → 16 → 17 → 18 → 19 →
20 (the required items USR-06, USR-07 and GRP-24, then the chosen Should items) → 21. If a second engineer joins, search indexing (16) can run beside groups (14 and 15), and
the Operations API (18) beside member and message search (17).

### Where the PRD exit criteria are checked now

The PRD release plan (section 12) ends each release in staging. v2 splits each exit criterion into a local check in
Part A and a staging check in Part B.

| PRD release | Exit criterion | v2: checked locally | v2: checked in staging |
|---|---|---|---|
| M0 Foundation | A "hello" API with sign-in; local start in under 30 minutes | Milestones 1–4 (done); onboarding time checked again in 21 | P3 |
| M1 Identity and orgs | F1 and F2 end to end | 10 through membership, 17 for F2 member search | P3 (smoke), P6 |
| M2 DMs | F3; load test with 5,000 connections | 13 (F3; k6 `local` profile as a sanity check) | P6 (k6 `staging` profile) |
| M3 Groups | F4, F5, F7; load test with groups of 10–100 members | 15 | P6 |
| M4 Search | F6; search time targets | 17 | P6 |
| M5 Hardening and beta | All Must items; NFR targets; private beta | 21 (every Must item that a local run can prove) | P6 (NFR targets, beta) |

## Rules for every milestone

A milestone is done when all of these are true. Check them on the last pull request of the milestone.

| Area | Rule |
|---|---|
| Deliverable | The deliverable test passes in `make verify` and on a clean local environment (`make reset && make up && make run`). The last pull request shows the commands and their output. Until P2 adds CI, this local run is the merge gate. |
| Local only | Part A adds no CI workflows, Kubernetes manifests, Helm charts, Argo CD applications or realm files outside `dev/`. When a milestone needs something that only the platform can provide (a realm setting, a Keycloak client, a secret, a configuration property, an external service, a port or a health indicator), add one line to `docs/platform-handoff.md`. |
| Requirements | Every PRD requirement ID in scope has at least one test. The test name or `@DisplayName` contains the ID, for example `GRP-07: only the group creator can remove people`. Milestone 21 builds its traceability report from these names. |
| Module rules | `ModularityTests` and the ArchUnit rules pass. A module uses only its own schema and the public API of other modules (TRD 4.4, 6.2, 6.6). |
| Data | Migrations follow the single version sequence and expand-and-contract (TRD 7.5). Every new table, column, constraint and index has a `COMMENT ON` in the same migration (`AGENTS.md`). Tenant tables reference `org.organization.id` by `org_id`. Chat tables have row-level security (TRD 7.4). The app role gets only the grants it needs. |
| API | Endpoints, error codes and pagination follow TRD 9.1, 9.4 and 9.5. Every POST declares exactly one retry policy. The OpenAPI file has no drift and no breaking change (oasdiff). Error `title` and `detail` are in simple English. |
| Security | Every endpoint under `/v1/orgs/{orgId}` has `@RequiresPermission`. From milestone 10 add one isolation case per public REST operation in the same PR, plus a conversation case where applicable. Include former members (TRD 12.4). Logs contain no message text, group names, emails or tokens (TRD 12.8). |
| Events | Every asynchronous listener has a stable `<module>.<purpose>` ID, runs on `listenerExecutor` and is idempotent under repeated and concurrent delivery. Event records only get new fields, never changed ones (TRD 4.4, 6.5). |
| Developer experience | `dev/seed/seed.sh`, `dev/http/*.http` and, from milestone 10, `make smoke` cover the new flows. `make verify` stays green and under 15 minutes on a laptop (QA-13). |
| Process | One branch per pull request, named as in milestones 2–4 (`m<N>/pr<NN>`, for example `m6/pr01`). Small pull requests. The plan, your answers and the pull request reports live in `docs/m<N>_prs.md`. A change to the design is an ADR or a TRD edit with a changelog entry in the same pull request. Coding agents follow the Git rule in `AGENTS.md`. |

## Done: milestones 1–4

| Milestone | What it delivered | Record |
|---|---|---|
| 1. Project knowledge in the repository | `docs/` with the PRD, TRD, ADRs, TRD notes and C4 model; `AGENTS.md` | — |
| 2. Module skeleton and build rules | Seven modules with `allowedDependencies`, named interfaces, ArchUnit rules with good and bad fixtures, Spotless, the `Documenter` and `make docs` | [`m2_prs.md`](m2_prs.md) |
| 3. API conventions and cross-cutting web features | Problem Details and the error code catalog, the 65,536-byte body limit, text normalization, UUIDv7, cursor pages, idempotency with Valkey, Bucket4j rate limits with a local fallback, request logs with masking, OpenAPI 3.1 with drift and oasdiff checks | [`m3_prs.md`](m3_prs.md), TRD 0.3.1 |
| 4. Event infrastructure | The JDBC event publication registry (V2), ShedLock (V3), the resubmission job, the bounded listener executor (TQ-07 resolved), registry metrics, the listener ID guard and event log privacy | [`m4_prs.md`](m4_prs.md), TRD 0.3.2 and 0.3.3 |

### Work that milestones 1–5 left for later

These items were planned for milestone 5 or named as follow-ups in the milestone 3 and 4 plans. Each one has a new home.

| Item | Source | Now in |
|---|---|---|
| Rate-limit buckets keyed by the Lalo user ID instead of issuer and subject | TRD 9.6; m3 Q15 | 6 |
| Operations API to list and resubmit failed event publications | TRD 6.5; m4 "not in this milestone" | 18 |
| Prometheus endpoint on the management port | TRD 15.2; m4 Q11 | 19 |
| Trace exporter settings in the application | TRD 15.1; m3 Q17 | 19 (app), P4 (collector) |
| Valkey outside the liveness and readiness groups, with its own health | TRD 13.3; m3 Q14 | 19 (app), P3 (probes) |
| Production problem type base and one page per error code | TRD 9.4; changelog 0.3.1 | 21 |
| CI pipeline, image build, signing, CI guards | TRD 13.5, 14.13; v1 milestone 5 | P2 |
| Release job that updates `api/released/openapi.json` | TRD 9.1; m3 | P2 |
| Same body limit at Traefik | TRD 12.7; m3 Q9 | P3 |
| Trusted forwarded-header sources; public ingress only through Traefik | TRD 9.6, 13.3; m3 Q15 | P3 |
| Management port never routed through the edge | TRD 13.3, 15.2; m4 Q11 | P3 |
| Keycloak realms as code with `keycloak-config-cli` | TRD 12.5; v1 milestones 5 and 6 | P3 |
| Prometheus scraping, alert rules and `promtool` tests | TRD 15.2, 15.3; m4 Q11 | P4 |
| Size the 3-node operations cluster; OpenBao, External Secrets Operator | Changelog 0.3.4; ADR-016 | P1 |
| Check that cosign can sign with the OpenBao transit engine | ADR-016 | P1 |
| Resubmission lease and Hikari budget checked under real load | TRD 6.5, 18.2 (TQ-07) | P6 |

---

# Part A: product backend (milestones 6–21)

Part A makes Lalo feature-complete and proves it on the local environment of TRD 14. Services run in Docker Compose.
Tests run under `make verify` with Testcontainers, using the same images as `compose.yaml`.

**Load tests in Part A.** Milestones 13, 15 and 17 commit k6 scripts with two profiles: `local` (small numbers that a
laptop can run, as a sanity check) and `staging` (the PRD numbers). Part A runs only the `local` profile. Its results
are a baseline, not proof of an NFR target. P6 runs the `staging` profile.

**Smoke checks.** Milestone 10 adds `make smoke`. It runs the PRD flows against a running stack. The base URL, the
token source and the mailbox are parameters, so P3 and P6 can run the same checks against staging. Milestones 13, 15
and 17 add flows F3 to F7.

## M1 Identity and organizations (milestones 6–10)

M1 lets people sign up, create an organization and bring in colleagues. PRD exit criterion: flows F1 and F2 work end
to end. Milestone 10 proves both locally through membership. Milestone 17 adds F2 member search. P3 repeats both in staging.

### Milestone 6: From token to user profile

**Goal:** a signed-in user calls `GET /v1/me` and gets a Lalo profile, created on the first call.

**Depends on:** 3, 4 (merged).

**Scope:** token validation of TRD 12.2, `CurrentUser`, `iam.identity_link`, `AccountProvisioned` (synchronous) and
`org.user_profile`, `EMAIL_NOT_VERIFIED`, `AccountEmailChanged` (the first real asynchronous listener), `GET` and
`PATCH /v1/me`, and user rate-limit buckets keyed by the Lalo user ID (TRD 9.6). Keycloak realm settings for ID-01 to
ID-08 and TRD 12.1 (password policy, brute-force protection, email verification, 30-minute reset link, token and
session lengths) **in `dev/keycloak/import` only**. Create `docs/platform-handoff.md` and list every realm setting, so
P3 can port it to the realm code. PRD ID-01…ID-09, USR-01…USR-05.

**Deliverable:**

- `make token USER=mehmet` and `GET /v1/me` return a profile; a second call returns the same user ID.
- Tests: concurrent first calls create exactly one `identity_link` row and one profile; an unverified account gets
  `403 EMAIL_NOT_VERIFIED`; a token with a wrong audience, issuer or algorithm gets `401`; a changed email in the token
  updates the profile, also when the event is delivered twice or concurrently.
- A test against Keycloak in Testcontainers, with the dev realm file: a password of 11 characters is rejected, and the
  account locks after 5 failed sign-ins.
- `docs/platform-handoff.md` lists the realm settings, each marked "all environments" or "local only".

**Prompt:**

```text
I work on the Lalo backend (repository lalo-backend): Java 25, Spring Boot 4.2, Spring Modulith 2.2, PostgreSQL 18, Keycloak 26.8, OpenSearch 3.6, Valkey 9, Maven. Read AGENTS.md first, then docs/TRD-v3.md sections 4.4, 6.4 (Identity, Organizations and Users), 6.5 (AccountProvisioned, AccountEmailChanged, delivery and retries), 7.1, 7.2 (schemas iam and org), 7.5, 8.1, 9.2 (/v1/me), 9.5 (visibility and permissions), 9.6 (user buckets), 12.1, 12.2, 12.8, 14.8, 14.13, ADR-002 and ADR-003, and docs/PRD-v3.md ID-01 to ID-09 and USR-01 to USR-05. Check the current code and docs/m4_prs.md before you plan, and reuse what exists. Milestones 1–4 are merged. Platform work is postponed until after milestone 21 (development guide v2): there is no CI, no staging and no realm code outside dev/. Prove everything with make verify and the local stack, and record what the platform must provide later in docs/platform-handoff.md. Session lengths (PRD Q6, ID-03): 7 days idle, 30 days maximum (TRD 12.1).

Milestone 6: from token to user profile.
- Token validation as in TRD 12.2 (issuer, audience lalo-api, RS256 only, 30 s clock skew) and a CurrentUser API in the Identity module.
- Migrations for iam.identity_link and org.user_profile, with comments on every object and grants for lalo_app.
- First-request provisioning (TRD 8.1): UUIDv7 user ID, AccountProvisioned published synchronously, profile created by the Organizations module in the same transaction, safe under concurrent first requests.
- EMAIL_NOT_VERIFIED. AccountEmailChanged with its asynchronous listener: a stable listener ID, the listenerExecutor, an idempotent effect, and the email redacted in toString(). GET /v1/me and PATCH /v1/me with validation.
- Switch the user rate-limit buckets from issuer and subject to the Lalo user ID through the authenticated principal, without an extra lookup (TRD 9.6).
- Keycloak realm settings for PRD ID-01 to ID-08 and TRD 12.1, in dev/keycloak/import only. Create docs/platform-handoff.md and list every realm setting, marked "all environments" or "local only".

Deliverable: make token USER=mehmet plus GET /v1/me returns a profile; tests for concurrent provisioning, unverified email, bad tokens and email change (also under repeated and concurrent delivery); a realm test against Keycloak in Testcontainers for the password policy and the brute-force lockout; docs/platform-handoff.md lists the realm settings.

Write the plan to docs/m6_prs.md in the structure of docs/m4_prs.md: deliverable, baseline, where the code goes, PR order, numbered steps (for each step: the files to create or change, the key code, the tests, and a command that proves the step works), deliverable → test, and open questions. Mark every point where the TRD or PRD is unclear or where you suggest another design, and ask me instead of assuming. Stop after the plan and wait for me.
```

### Milestone 7: Authorization and security audit log

**Done locally on 14 December 2026.** All eight branches passed local acceptance. Milestone 8
now supplies the Organizations membership lookup on the local branches.

**Goal:** check the required permission on every organization endpoint and record security events.

[Design decisions](m7_prs.md#design-decisions) recorded on 14 December 2026 in
[TRD 0.3.7](TRD-changelog.md#037--2026-12-14). See the [implementation reports](m7_prs.md#reports) for local proof and the [handoff](platform-handoff.md) for deployment settings.
The prompt below records the original planning request.

**Depends on:** 6.

**Scope:** `Permission`, the role-to-permission map of PRD section 8, `AccessPolicy`, the `MembershipProvider` SPI (a
test double until milestone 8), `@RequiresPermission` on the `WebOrder.PERMISSION` interceptor from milestone 3, the
test that checks every endpoint under `/v1/orgs/{orgId}`, the visibility rules of TRD 9.5 (`ORGANIZATION_NOT_FOUND`,
`NOT_A_MEMBER`, normal 404 for foreign resources), `iam.security_audit_log` (monthly partitions, append-only for the
app role, one year visible), the transactional audit writer, `GET /v1/orgs/{orgId}/audit-log` and the
Keycloak account event importer. PRD ID-09, ID-10, ID-13.

**Deliverable:**

- A parameterized test covers every row of the PRD section 8 table for Owner, Admin, Member, former member and
  non-member.
- The coverage test fails when a new endpoint under `/v1/orgs/{orgId}` has no `@RequiresPermission`.
- A caller who never belonged to the organization gets `404 ORGANIZATION_NOT_FOUND`; a former member gets
  `403 NOT_A_MEMBER` before any resource lookup or replay; a denied request reserves no idempotency key.
- `UPDATE` and `DELETE` on `security_audit_log` fail for `lalo_app`; the audit API returns entries only to Owners and
  Admins.
- Import sign-ins, failed attempts and password changes once each. Keep account events out of organization
  history. Verify real realm settings, retry and recovery. Record platform requirements in the handoff.

**Prompt:**

```text
I work on the Lalo backend (repository lalo-backend): Java 25, Spring Boot 4.2, Spring Modulith 2.2, PostgreSQL 18, Keycloak 26.8, OpenSearch 3.6, Valkey 9, Maven. Read AGENTS.md first, then docs/TRD-v3.md sections 6.2 (how Identity checks roles without a cycle), 6.4 (Identity), 6.6, 7.2 (security_audit_log), 7.6, 9.1 (request order and POST retries), 9.5 (visibility and permissions), 12.3, 12.4, 12.8, ADR-003, and docs/PRD-v3.md section 8 and ID-09, ID-10, ID-13. Check the current code and docs/m6_prs.md before you plan, and reuse what exists. Milestones 1–4 and 6 are merged. Platform work is postponed until after milestone 21 (development guide v2): prove everything with make verify and the local stack, and record what the platform must provide later in docs/platform-handoff.md.

Milestone 7: authorization and security audit log.
- Permission enum and the role-to-permission map that matches PRD section 8.
- AccessPolicy.check(userId, orgId, permission) in the Identity module, using the MembershipProvider SPI in identity::spi. Until the Organizations module implements it (milestone 8), use a test double.
- @RequiresPermission on controller methods, enforced by the WebOrder.PERMISSION interceptor from milestone 3, so a denial reserves no idempotency key. A test over all request mappings fails when an endpoint under /v1/orgs/{orgId} lacks it.
- The visibility rules of TRD 9.5: unknown organization or never a member → 404 ORGANIZATION_NOT_FOUND; left or removed → 403 NOT_A_MEMBER before resource lookup or replay; foreign resources → the normal 404 of that resource type. Keep the reviewed set of 403 codes.
- iam.security_audit_log: monthly partitions, append-only grants for lalo_app, a ShedLock job that creates future partitions and drops partitions older than 1 year, a writer API for other modules, and GET /v1/orgs/{orgId}/audit-log for Owners and Admins with cursor paging.
- ID-13 lists sign-in, failed sign-in and password change, which happen in Keycloak. The TRD does not say how these reach the audit log. Propose options (for example a Keycloak event listener provider, or reading Keycloak events through the admin API) with pros and cons and with what each option needs from the platform later, and ask me before you choose.

Deliverable: a parameterized permission matrix test for PRD section 8, including former members and non-members; the endpoint coverage test; tests for ORGANIZATION_NOT_FOUND and NOT_A_MEMBER; a test that lalo_app cannot update or delete audit rows; audit API tests.

Write the plan to docs/m7_prs.md in the structure of docs/m4_prs.md: deliverable, baseline, where the code goes, PR order, numbered steps (for each step: the files to create or change, the key code, the tests, and a command that proves the step works), deliverable → test, and open questions. Mark every point where the TRD or PRD is unclear or where you suggest another design, and ask me instead of assuming. Stop after the plan and wait for me.
```

### Milestone 8: Organizations and members

**Done locally on 14 December 2026.** All eight local branches passed [acceptance](m8_prs.md#reports).
The [17 decisions](m8_prs.md#design-decisions) and [TRD 0.3.8](TRD-changelog.md#038--2026-12-14)
govern implementation. See the [platform handoff](platform-handoff.md#organizations-milestone-8) for deployment settings.

**Goal:** A verified user creates an organization. Owners manage roles. Owners and Admins manage membership
within their permissions.

**Depends on:** 7.

**Scope:** V8 `org.organization`, V9 `org.membership`, creation and listing at `/v1/orgs`, GET and PATCH
at `/v1/orgs/{orgId}`, memberships in both profile responses, member list, role change, removal,
leave, the "at least one Owner" rule, the ORG-16 member limit, `MemberDirectory`, the real `MembershipProvider`, events
`OrganizationCreated`, `MemberJoined`, `MemberRoleChanged` and `MemberRemoved`, and audit entries. PRD ORG-01, ORG-02,
ORG-07…ORG-10, ORG-16, USR-04.

**Deliverable:**

- Prove F1 steps 6–7 with probe and real tokens. Read the profile, create “Acme Design” with slug
  `acme-design` and a UUID idempotency key, then verify the Owner role on both lists and organization GET.
- Test permission checks after the organization lock, the last free place, audit rollback and replay
  after removal. Record `org-create` (10/hour per user) and `lalo.organizations.max-members` (10,000)
  in the handoff.
- Tests for every ORG rule, including: an Admin cannot remove an Owner; the last Owner cannot leave or be demoted; two
  Owners who demote each other at the same time leave at least one Owner.
- `@ApplicationModuleTest` with the Scenario API: removing a member publishes `MemberRemoved` with reason REMOVED.
- A removed member gets `403 NOT_A_MEMBER` on the next request (ID-11, API part).

**Prompt:**

```text
I work on the Lalo backend (repository lalo-backend): Java 25, Spring Boot 4.2, Spring Modulith 2.2, PostgreSQL 18, Keycloak 26.8, OpenSearch 3.6, Valkey 9, Maven. Read AGENTS.md first, then docs/TRD-v3.md sections 6.4 (Organizations and Users), 6.5, 7.2 (schema org), 7.3, 8.8 (steps 1–3), 9.2 (organization and member endpoints), 9.5, 12.3, 12.4, and docs/PRD-v3.md section 8, ORG-01, ORG-02, ORG-07 to ORG-10, ORG-16, USR-04 and flow F1. Check the current code and docs/m7_prs.md before you plan, and reuse what exists. Milestones 1–4, 6 and 7 are merged. Platform work is postponed until after milestone 21 (development guide v2): prove everything with make verify and the local stack, and record what the platform must provide later in docs/platform-handoff.md. Only Owners and Admins see member email in lists and search results (PRD Q4).

Milestone 8: organizations and members.
- Migrations for org.organization and org.membership, with the indexes of TRD 7.3 and comments on every object.
- Endpoints: POST /v1/orgs, GET /v1/orgs, GET and PATCH /v1/orgs/{orgId}, GET /v1/orgs/{orgId}/members (details only for Owner and Admin), PATCH and DELETE /v1/orgs/{orgId}/members/{userId}, POST /v1/orgs/{orgId}/leave.
- Rules: unique slug (case-insensitive), slug change by Owner only, at least one active Owner checked in the same transaction (safe under concurrency), Admin cannot remove Owners or Admins, member limit per organization from configuration.
- MemberDirectory (isActiveMember, activeMembers, displayNames, streamMembers) and the real MembershipProvider; remove the test double. Former members get 403 NOT_A_MEMBER (TRD 9.5).
- Events OrganizationCreated, MemberJoined, MemberRoleChanged, MemberRemoved (reason REMOVED or LEFT) and audit entries for organization creation, slug changes, role changes, removals and departures.
- Update dev/http with the F1 requests.

Deliverable: F1 works through the API; tests for every ORG rule, including a concurrency test for the last Owner; a Scenario test for MemberRemoved; a removed member gets 403 NOT_A_MEMBER at once.

Follow the existing decisions and PR order in docs/m8_prs.md. Record proof for each completed PR.
```

### Milestone 9: Invitations and email

**Done locally on 14 December 2026.** See the [PR 1–8 reports](m9_prs.md#reports),
[design decisions](m9_prs.md#design-decisions) and [TRD 0.3.9](TRD-changelog.md#039--2026-12-14).
The invitation flow uses preverified Ines. Milestone 10 covers fresh sign-up and milestone 17 adds search.

**Goal:** An Owner or Admin invites colleagues by email. An invitee joins through a secure link.

**Depends on:** 8.

**Scope:** V10 `org.invitation`, V11 `notify.email_log`, the six invitation operations, audited state
changes, asynchronous mail delivery and local sample data. Cover ORG-03–06, ORG-16, ID-09, ID-13,
NFR-11 and NFR-15. The [PR plan](m9_prs.md#pr-order) assigns each decision and test to a step.

**Deliverable:**

- Prove F2 with Olivia and preverified Ines using Keycloak, Mailpit and the application. Check the
  email, anonymous preview, verified acceptance and active membership. Repeat with probe tokens.
  Milestone 10 covers fresh sign-up and verification. Milestone 17 adds F2 step 6 with member search.
- Test the permission matrix including Owner-only ADMIN resend, scoped paging, replay after demotion,
  rolling 24-hour quota, send limits, seven-day expiry, concurrent changes and audit rollback.
- Test hash-only storage, replacement, revocation and email mismatch. A used link cannot grant access
  again. The same active account can retry for current detail without another audit entry or event.
- Verify one message on repeated and concurrent delivery. Simulate rollback after SMTP acceptance.
  The retry can send another message with a fresh Message-ID. Only the committed link works.
- Run `make seed` twice for Acme Design and Globex (TRD §14.8 steps 1–2). Update `dev/http`.
  Record sender, link base, limits, SMTP, secret references and monitoring in `docs/platform-handoff.md`.
  P3 provides Postfix and P4 adds the alerts.

**Verification.** Run `make verify` for the real Keycloak and Mailpit flow, the endpoint
permission matrix and the rollback and retry cases. On a fresh local stack, run `make seed` twice.
The second run leaves four accepted invitations and four emails. See the [final checks](m9_prs.md#final-acceptance-check).

### Milestone 10: Isolation suites and local M1 acceptance

**Complete on 14 December 2026.** See the [16 decisions](m10_prs.md#design-decisions),
[PR order](m10_prs.md#pr-order) and [TRD 0.3.10](TRD-changelog.md#0310--2026-12-14).
[PRs 1–7 and local acceptance](m10_prs.md#reports) passed through membership. F2 member search follows in milestone 17.

**Goal.** Check that callers cannot read or change another organization’s data. Prove F1 and F2
through membership on the local stack with fresh accounts.

**Depends on milestone 9.** P2 adds CI and P3 supplies staging after the product-ready gate.

**Scope and deliverables**

- For NFR-10 and G5 compare the committed contract, the suite’s live OpenAPI document and public
  MVC routes. Add one case per operation by method and path. Cover tenant, own-data and token routes.
  Fail on missing or stale cases, hidden routes and broken fixtures. See [TRD §12.4](TRD-v3.md#124-isolation-three-layers).
- With real Keycloak tokens check never joined (404), left and removed (403), and foreign resources
  under an allowed path (the same 404 as a missing ID). Test Owners of one and both organizations,
  lists and cross-organization cursors. Check response privacy and unchanged state in both organizations.
- Build and self-test the conversation engine for direct access, listings and replay after revocation.
  Chat adds real cases from 11. Run the catalogs without Docker and both suites in `make verify`.
- Share the Java checks between `make smoke` and `SmokeIT`. Register the Owner and invitee on Keycloak
  pages and verify each by email. Use local Mailpit and `lalo-dev-cli` by default. Also test PKCE with
  `lalo-web`. Prove first profile creation, ownership, invitation, preview, membership and single-use
  reset (ID-05). Report F2 step 6 as skipped until 17. Smoke runs independently of seed data.
- Follow the [acceptance check](m10_prs.md#final-acceptance-check) on a disposable local stack.
  Record results per PR and add the P2 and P3 settings to the platform handoff in PR 7.

**Implementation prompt**

```text
Read AGENTS.md, docs/m10_prs.md and TRD 0.3.10 §§9.1, 9.2, 9.4–9.5, 12.1, 12.4, 13.5, 14.8–14.13 and 17.
Follow the recorded decisions and PR order for milestone 10. Implement PR <number> and record its proof.
Keep platform work in Part B. Do not mark milestone 10 done until PR 7 passes local acceptance.
```

## M2 Direct conversations (milestones 11–13)

M2 delivers 1:1 chat with real-time delivery. PRD exit criterion: flow F3 works, and a load test with 5,000 connections
passes. Part A proves F3 locally and runs a small k6 profile; P6 runs the 5,000-connection test in staging.

### Milestone 11: Chat storage and direct messages over REST

**Complete locally, 15 December 2026.** All seven implementation PRs and the clean-stack
acceptance passed. See the [milestone reports](m11_prs.md#reports),
[F3 and seed proof](m11_prs.md#pr-6--f3-over-rest-seed-and-request-collection-15-december-2026)
and [final acceptance results](m11_prs.md#pr-7--handoff-documents-and-acceptance-15-december-2026).
[Q1–Q18](m11_prs.md#design-decisions) and [TRD 0.3.15](TRD-changelog.md#0315--2026-12-15)
record the design.

**Goal.** Two members of one organization open a DM, send messages in one order without
duplicates and read history over REST. This milestone depends on 8 and 10.

**Scope and deliverables**

- Implement V12–V14 with 16 message partitions, constraints, comments, grants and RLS.
  Include `closed_at`, its constraint and `conversation_closed_at_idx` in V12 (GRP-24).
  Milestone 14 sets the closure time and milestone 20 purges closed groups.
  Test fresh and reused `lalo_app` connections, wrong scope and transaction-bound `OrgScope`.
- Open or get one DM per pair, read one conversation, send and page through history.
  Follow [TRD §8.3](TRD-v3.md#83-send-a-message-dm-or-group) and [§9.2](TRD-v3.md#92-endpoints-phase-1).
  Provide `ConversationAccess`, `ConversationCreated`, `MessagePosted` and the Chat errors.
  Add both isolation cases and update OpenAPI with each operation.
- PR 2 adds `MemberDirectory.lockActiveOrganization` using `FOR SHARE` in the caller’s
  transaction. PR 3 uses it on DM open. PR 4 locks the conversation first on sends, then
  the organization. Recheck `CHAT_USE` in a fresh statement and hold the locks until commit
  or rollback. Prove both orders against removal and leave for sender and peer. Pause after
  authorization to prove the exit waits. Check that other conversations can send concurrently.
- Prove CHT-01–04, CHT-06–09 and CHT-12. Race DM creation, 50 sends for sequences 1–50
  and retries for a single row. Test private read state (CHT-11) and access after lock waits. Check 404 after participation loss
  with a group fixture and 403 after organization exit through the API. Repeat the 404 through
  the group API in milestone 14.
- Exercise F3 steps 1–4 with real tokens and `dev/http/direct-messages.http`. Use the member
  list until search in 17. Seed 120 messages in three DMs and check a second run.
  Milestone 12 adds read state, conversation lists and `message-send` with its 429 test.
  Milestone 13 adds real-time delivery (CHT-05) and F3 to `make smoke`.

**Implementation prompt**

```text
Read AGENTS.md, docs/m11_prs.md and TRD 0.3.15 §§6.4–6.6, 7.1–7.5, 8.3–8.4, 8.8–8.9,
9.1–9.6, 12.3–12.4, 12.7, 14.8 and 17. Check ADR-004–006, ADR-019 and ADR-020 in §19
and PRD CHT-01–09, CHT-11 (privacy), CHT-12, GRP-24 (schema) and F3. Follow the recorded decisions and PR order.
Implement PR <number> and record its proof. Keep platform work in Part B. Record platform
requirements in docs/platform-handoff.md in PR 7. Mark milestone 11 complete only after
the final local acceptance check passes.
```

### Milestone 12: Conversation list, read state, edit and delete

**Complete locally, 15 December 2026.** All seven implementation PRs passed their checks.
See the [reports and local acceptance results](m12_prs.md#reports), [design decisions](m12_prs.md#design-decisions)
and [platform handoff](platform-handoff.md#chat-lists-read-state-edit-and-delete-milestone-12).
[TRD 0.3.16](TRD-changelog.md#0316--2026-12-15) records the API and transaction rules.

**Goal.** A member sees their conversations with unread counts, marks them as read and edits
or deletes their own messages. This milestone depends on 11.

**Scope and deliverables**

- Share one summary across list, detail, DM open and PUT read. Test newest-first paging,
  kind filters, versioned previews, the “Removed member” label and caller-only unread counts
  (CHT-10, ORG-09). Keep group fields for 14.
- Lock the conversation first, then the organization for PUT read, edit and delete. Recheck
  access after waits. Test forward-only private read state and prove F3 step 6 with real tokens.
  Ines reads the DM and her unread count falls to zero (CHT-11).
- Only active senders can edit and delete their own USER messages. Test peer exit, version
  increments, no-ops, events and tombstones without text in live data (CHT-12, CHT-14,
  CHT-15, CHT-21). Leave real-time delivery for 13 and search removal for 16.
- Share `message-send` across sends, edits and deletes (10/s and 300/min per user). Test 429
  with `Retry-After` on the eleventh attempt in one refill interval (CHT-13). Verify seed twice.
  Add both isolation cases and regenerate OpenAPI with each new operation.

**Implementation prompt**

```text
Read AGENTS.md, docs/m12_prs.md and TRD 0.3.16 §§6.4–6.5, 7.2–7.4, 7.6, 8.3–8.4, 8.8,
9.1–9.6, 10.2–10.4, 12.3–12.4, 12.7–12.8, 14.8 and 17. Check PRD CHT-10–15, CHT-21,
ORG-09, Q5 and F3. Follow the recorded decisions and implement PR <number> in order.
Record the proof in docs/m12_prs.md. Keep platform work in Part B. In PR 7 update
docs/platform-handoff.md and mark the milestone complete only after local acceptance.
```

### Milestone 13: Real-time delivery

**Goal.** Deliver messages, edits and deletes to the intended participants across Backend
instances. Deliver read changes only to the reader’s devices.

**Depends on:** 12.

**Scope:** one-time tickets in Valkey (the existing `realtime-ticket` rate limit), the WebSocket endpoint, the session
registry, per-user Valkey channels, the event envelope, listeners for message, conversation and read events,
`MemberRemoved` (stop events of that organization within 10 seconds, `membership.removed`), connection limits, pings,
the account re-check, graceful WebSocket shutdown (`server.shutdown`, close code 1012), the metrics `lalo.realtime.*`,
the event protocol document next to the OpenAPI file (ADR-010), a k6 script with `local` and `staging` profiles, and F3
in `make smoke`. PRD CHT-05, CHT-11 (other devices), ID-11, NFR-02.

**Deliverable:**

- The `websocat` example of TRD 14.9 shows `message.created` when another user sends a DM.
- An integration test with two Backend instances: a socket on instance B receives a message that was sent through
  instance A.
- Tests: a ticket works only once and expires after 30 s; the 11th session of a user is refused; a removed member stops
  getting that organization's events within 10 s; on shutdown, clients get `server.shutdown` and close code 1012.
- The k6 `local` profile runs against the local stack and passes its sanity thresholds. The `staging` profile (5,000
  connections, delivery p95 under 500 ms) is committed and runs in P6.

**Prompt:**

```text
I work on the Lalo backend (repository lalo-backend): Java 25, Spring Boot 4.2, Spring Modulith 2.2, PostgreSQL 18, Keycloak 26.8, OpenSearch 3.6, Valkey 9, Maven. Read AGENTS.md first, then docs/TRD-v3.md sections 6.4 (Realtime), 6.5, 8.3 (step 7), 8.4, 8.8 (step 4), 9.6, 10 (all), 13.6, 14.9, 15.2, 16.1, 17 (load), ADR-009 and ADR-010, and docs/PRD-v3.md CHT-05, CHT-11, ID-11, NFR-02 and flow F3. Check the current code and docs/m12_prs.md before you plan, and reuse what exists. Milestones 1–4 and 6–12 are merged. Platform work is postponed until after milestone 21 (development guide v2): there is no staging. Prove everything with make verify and the local stack, and record what the platform must provide later in docs/platform-handoff.md.

Milestone 13: real-time delivery.
- POST /v1/realtime/tickets (256-bit ticket in Valkey for 30 s, GETDEL on use) with the realtime-ticket rate-limit policy from milestone 3. Tickets are never replayed.
- WebSocket endpoint /v1/realtime?ticket=, account status check, active organizations of the user.
- Session registry per instance and Valkey pub/sub channels rt:u:{userId} (subscribe on the first session, unsubscribe on the last).
- The event envelope of TRD 10.2 and idempotent listeners for MessagePosted, MessageEdited, MessageDeleted, ConversationCreated (DMs for now) in one pipelined batch per event. Deliver ConversationRead only to the reader. Test delayed edits after deletion and out-of-order read events.
- MemberRemoved: a control message so all instances stop that organization's events for the user and send membership.removed (ID-11, within 10 s).
- Limits and health from TRD 10.5: 10 sessions per user, ping every 25 s, send buffer and time limit, account re-check every 5 minutes, graceful shutdown with server.shutdown and close code 1012 (TRD 13.6).
- Metrics lalo.realtime.delivery, lalo.realtime.fanout.receivers, lalo.realtime.connections.
- Document the WebSocket event protocol next to api/openapi.json (ADR-010).
- A k6 script with two profiles: local (small, for a laptop, as a sanity check) and staging (5,000 connections, delivery p95 under 500 ms, run later in P6). Propose the folder and a make target.
- Add F3 to make smoke, including a WebSocket check.

Deliverable: websocat demo; a two-instance integration test; tests for tickets, session limit, ID-11 and graceful shutdown; the k6 local profile passes; the staging profile is committed.

Write the plan to docs/m13_prs.md in the structure of docs/m4_prs.md: deliverable, baseline, where the code goes, PR order, numbered steps (for each step: the files to create or change, the key code, the tests, and a command that proves the step works), deliverable → test, and open questions. Mark every point where the TRD or PRD is unclear or where you suggest another design, and ask me instead of assuming. Stop after the plan and wait for me.
```

## M3 Groups (milestones 14–15)

M3 adds private groups of up to 100 members. PRD exit criterion: flows F4, F5 and F7 work, and a load test with groups
of 10 to 100 members passes. Part A proves the flows locally; P6 runs the group load test in staging.

### Milestone 14: Groups core

**Goal:** members create groups and add people, the group creator removes people, everyone can leave, and the history
records every change.

**Depends on:** 12.

**Scope:** create (TRD 8.5), add (8.6), remove and leave (8.7), the next group creator rule and closed groups with
`closed_at` (GRP-10; the GRP-24 purge follows in 20), rename (GRP-19, Should), member list, `GroupPolicy`, system
messages and their API form, the full-history warning in the add-members OpenAPI description (GRP-06, PRD Q9), the
group size limit `lalo.chat.groups.max-members` (default 100, PRD Q10) and the existing
`group-create` and `group-add` rate limits, `Idempotency-Key` with Chat's replay access check (`ReplayAccess` from
milestone 3), the error codes of TRD 9.5, events `ConversationCreated` (GROUP), `GroupMembersAdded`,
`GroupMembersRemoved`, `GroupUpdated`, and the metric `lalo.group.change`. PRD GRP-01…GRP-13, GRP-15…GRP-19.

**Deliverable:**

- F4 and F5 work over REST, and `make seed` creates "Release team" (TRD 14.8).
- `GroupPolicyMatrixTest` covers every action of PRD 8.1 for group creator, group member and outsider, including
  Owners and Admins of the organization (GRP-16).
- A concurrency test runs parallel send, add, remove and leave on one group and checks: the member list for each
  sequence number is exact; nobody gets a message after their removal; a group with members has exactly one group
  creator.
- A new member's unread count shows only the join message (GRP-06).
- Race group creation, additions and sends against organization exit in both orders. An exit
  that commits first prevents admission and excludes the user from new message recipients.
- A same-key retry after the caller was removed from the group returns `404 CONVERSATION_NOT_FOUND`, not the stored
  response.

**Prompt:**

```text
I work on the Lalo backend (repository lalo-backend): Java 25, Spring Boot 4.2, Spring Modulith 2.2, PostgreSQL 18, Keycloak 26.8, OpenSearch 3.6, Valkey 9, Maven. Read AGENTS.md first, then docs/TRD-v3.md sections 6.4 (Chat), 6.5 (group events and SystemMessage), 6.6, 7.2 (chat tables, system_event), 7.3, 8.5, 8.6, 8.7, 9.1 (request order and POST retries), 9.2 (group endpoints), 9.3, 9.5, 9.6, 12.3, 12.7, 15.2, 17 (concurrency), ADR-019 (full record in TRD section 19), and docs/PRD-v3.md section 8.1, GRP-01 to GRP-19 and flows F4 and F5. Check the current code and docs/m13_prs.md before you plan, and reuse what exists. Milestones 1–4 and 6–13 are merged. Platform work is postponed until after milestone 21 (development guide v2): prove everything with make verify and the local stack, and record what the platform must provide later in docs/platform-handoff.md. Group size limit (PRD Q10): default 100, set by Platform Operators through lalo.chat.groups.max-members (TRD 6.4). Closed groups (PRD Q2, TQ-05 resolved): set closed_at when a group closes; the GRP-24 purge comes in milestone 20.

Milestone 14: groups core.
- Reuse milestone 11's shared organization lock (TRD 8.3, 8.8). For an existing conversation lock it first. Recheck the caller and group admission targets in the transaction. Test both commit orders with organization exit.
- POST /v1/orgs/{orgId}/conversations/groups, POST .../members, DELETE .../members/{userId}, POST .../leave, PATCH (rename), GET .../members, and the group form of GET conversation, exactly as the flows in TRD 8.5 to 8.7 describe (conversation lock, joined_seq, last_read_seq rules, member_count, closed groups).
- GroupPolicy for PRD 8.1, including GRP-11 (only the creator re-adds people the creator removed) and GRP-16 (organization roles give no group rights).
- The next group creator: smallest (joined_seq, user_id) (GRP-10).
- System messages with system_event, and their API form from TRD 9.3.
- Group size limit from lalo.chat.groups.max-members (default 100), and the group-create and group-add rate-limit policies from milestone 3 (group-add charges one token per requested ID, TRD 8.6).
- Set status CLOSED and closed_at when the last member leaves (TRD 7.2, 8.7).
- The add-members OpenAPI description says that added people see the full history and that apps must warn first (GRP-06, TRD 8.6).
- @Idempotent create and add with the Idempotency-Key building block from milestone 3. Chat implements the replay access check, so a retry never returns a stored response to a person who lost access (TRD 9.1, 12.3).
- Production Chat error codes for groups (TRD 9.5).
- Events ConversationCreated (GROUP), GroupMembersAdded, GroupMembersRemoved and GroupUpdated, with member lists read under the lock.
- Metric lalo.group.change with the type tag.
- Extend make seed with the group "Release team" and dev/http with F4 and F5.

Deliverable: F4 and F5 over REST; GroupPolicyMatrixTest for every action and role; the concurrency test from TRD 17; the GRP-06 unread test; a same-key retry after removal returns 404.

Write the plan to docs/m14_prs.md in the structure of docs/m4_prs.md: deliverable, baseline, where the code goes, PR order, numbered steps (for each step: the files to create or change, the key code, the tests, and a command that proves the step works), deliverable → test, and open questions. Mark every point where the TRD or PRD is unclear or where you suggest another design, and ask me instead of assuming. Stop after the plan and wait for me.
```

### Milestone 15: Groups in real time, and leaving the organization

**Goal:** group changes appear on all devices at once, and a person who leaves the organization leaves all its groups.

**Depends on:** 13 and 14.

**Scope:** Realtime listeners for the group events (`conversation.created`, `conversation.joined`,
`conversation.left`, `conversation.updated`, system messages as `message.created`); `OrganizationExitListener` for
`MemberRemoved` with reasons REMOVED, LEFT and ACCOUNT\_DELETED (TRD 8.8 step 5), including closing a group whose last
member leaves (`closed_at`, GRP-24); conversation isolation cases for
people who left or were removed; a group k6 script with `local` and `staging` profiles; F4, F5 and F7 in `make smoke`.
PRD GRP-08, GRP-13, GRP-14, ID-11, flow F7.

**Deliverable:**

- F4, F5 and F7 work end to end on the local stack, with WebSocket clients for every person in the flow.
- Delay group cleanup after an organization exit. The former member cannot send (403).
  Other members can send and the new message event excludes the former member. Resume cleanup
  and verify it finds every admission committed before exit, once per group.
- A removed person's apps get `conversation.left` and no later event of the group; this takes less than 10 s.
- A Scenario test: `MemberRemoved` ends all group memberships of the person in that organization, with
  `MEMBER_LEFT_ORGANIZATION` system messages and a new group creator where needed, also under repeated delivery. A
  group whose last member leaves the organization is CLOSED with `closed_at` set.
- The k6 `local` group profile passes its sanity thresholds. The `staging` profile (groups of 10 to 100 members,
  delivery p95 under 500 ms) is committed and runs in P6.

**Prompt:**

```text
I work on the Lalo backend (repository lalo-backend): Java 25, Spring Boot 4.2, Spring Modulith 2.2, PostgreSQL 18, Keycloak 26.8, OpenSearch 3.6, Valkey 9, Maven. Read AGENTS.md first, then docs/TRD-v3.md sections 6.4 (Chat, Realtime), 6.5, 7.4, 8.5 to 8.8, 10.2, 10.3, 12.4, 16.1, 17, 18.1 (TR-07, TR-09), and docs/PRD-v3.md GRP-08, GRP-13, GRP-14, ID-11 and flows F4, F5 and F7. Check the current code and docs/m14_prs.md before you plan, and reuse what exists. Milestones 1–4 and 6–14 are merged. Platform work is postponed until after milestone 21 (development guide v2): there is no staging. Prove everything with make verify and the local stack, and record what the platform must provide later in docs/platform-handoff.md.

Milestone 15: groups in real time, and leaving the organization.
- Test sends while OrganizationExitListener is paused after exit commits (TRD 8.3, 8.8). Measure lock waits, removal progress and send latency under mixed traffic (TR-07).
- Realtime listeners for ConversationCreated (GROUP), GroupMembersAdded, GroupMembersRemoved and GroupUpdated that send conversation.created, conversation.joined, conversation.left (with reason), conversation.updated and message.created for each system message, to the right people as TRD 8.5 to 8.7 list them.
- OrganizationExitListener (idempotent @ApplicationModuleListener) for MemberRemoved with reasons REMOVED, LEFT and ACCOUNT_DELETED: one small transaction per group in conversation ID order, with the event's organization scope set in each transaction, end_reason LEFT_ORGANIZATION, system message MEMBER_LEFT_ORGANIZATION, creator hand-over (GRP-10), GroupMembersRemoved. If no members are left, set status CLOSED and closed_at in the same transaction (TRD 8.8 step 5, GRP-24). Each separately committed step is protected on its own.
- Conversation isolation cases for people who left or were removed (REST and WebSocket).
- A k6 group script with two profiles: local (sanity check) and staging (groups of 10 to 100 members, run later in P6).
- Add F4, F5 and F7 to make smoke.

Deliverable: F4, F5 and F7 end to end on the local stack with WebSocket clients; removed people stop getting group events within 10 s; a Scenario module test for the organization exit, including repeated delivery; the k6 local profile passes; the staging profile is committed.

Write the plan to docs/m15_prs.md in the structure of docs/m4_prs.md: deliverable, baseline, where the code goes, PR order, numbered steps (for each step: the files to create or change, the key code, the tests, and a command that proves the step works), deliverable → test, and open questions. Mark every point where the TRD or PRD is unclear or where you suggest another design, and ask me instead of assuming. Stop after the plan and wait for me.
```

## M4 Search (milestones 16–17)

M4 lets members find colleagues and old messages. PRD exit criterion: flow F6 works, and the search time targets pass.
Part A proves F6 and the 5-second index target locally; P6 proves the latency target at scale in staging.

### Milestone 16: Search indexing

**Goal:** every member and every user message is in OpenSearch within 5 seconds, and the indexes can be rebuilt from
PostgreSQL without downtime.

**Depends on:** 8 and 12 (can start beside 14).

**Scope:** the OpenSearch client and `lalo.search.uris`, index versions `lalo-members-v1` and `lalo-messages-v1` with
aliases, ICU analyzers and edge n-grams, shards and routing by `org_id`, `search.index_state`, listeners for member and
message events with external versioning, purge on `OrganizationDeleted`, full rebuild with dual writes and alias swap
through the Operations API, the nightly reconciliation job, the metric `lalo.search.index.lag`, the OpenSearch test
image, `make reindex`, and the optional `tools` Compose profile with `make tools`. The Operations API gets its security
here: the `lalo-ops` issuer, the `lalo-operator` role and a private OpenAPI group. PRD SRC-06, SRC-10.

**Deliverable:**

- An integration test: a new, edited or deleted message is visible in the index within 5 s; a late `MessagePosted`
  after `MessageDeleted` does not bring the message back.
- `make reindex` rebuilds both indexes; searches during the rebuild keep returning results, and the alias moves at the
  end.
- The reconciliation job finds and re-indexes a document that was removed from OpenSearch by hand.
- `/ops/v1/*` rejects tokens from the `lalo` realm, and the public OpenAPI file contains no `/ops/v1` path.

**Prompt:**

```text
I work on the Lalo backend (repository lalo-backend): Java 25, Spring Boot 4.2, Spring Modulith 2.2, PostgreSQL 18, Keycloak 26.8, OpenSearch 3.6, Valkey 9, Maven. Read AGENTS.md first, then docs/TRD-v3.md sections 6.4 (Search), 6.5, 7.2 (schema search), 7.4 (rebuild one organization at a time), 8.9 (indexing), 9.1 (OpenAPI: the internal operations group), 9.2 (Operations API), 11 (all), 12.1, 14.2, 14.7, 14.10, 14.11, 15.2, 16.2, ADR-008 (in docs/adrs/) and ADR-020 (only in TRD section 19), and docs/PRD-v3.md SRC-06 and SRC-10. Check the current code and docs/m15_prs.md before you plan, and reuse what exists. Milestones 1–4 and 6–15 are merged. Platform work is postponed until after milestone 21 (development guide v2): prove everything with make verify and the local stack, and record what the platform must provide later in docs/platform-handoff.md (for example the OpenSearch user and its index rights, TRD 11.5). Self-installed edition (PRD Q1, TQ-03 resolved): not planned for Phase 1; keep the Search module behind its own interfaces (TRD TC-07).

Milestone 16: search indexing.
- OpenSearch Java client configured from lalo.search.uris (LocalProfileGuard already checks this key), and the OpenSearch image with analysis-icu in TestImages (built from dev/opensearch/Dockerfile).
- Index versions lalo-members-v1 and lalo-messages-v1 with the mappings, analyzers, shard counts, routing and refresh interval of TRD 11.1 and 11.2, behind the aliases; schema search with index_state.
- Idempotent listeners: member documents from MemberJoined, MemberRoleChanged, MemberRemoved and UserProfileChanged; message documents from MessagePosted, MessageEdited and MessageDeleted with version_type external; purge on OrganizationDeleted. System messages are never indexed.
- Full rebuild (TRD 11.4) through MemberDirectory.streamMembers and MessageExport, with dual writes during the rebuild and an alias swap at the end, started by an Operations API endpoint.
- Operations API security: a second JWT issuer for realm lalo-ops, role lalo-operator, and paths /ops/v1 that reject lalo realm tokens. Start the private operations OpenAPI group; the public contract stays /v1 only.
- Nightly reconciliation job (ShedLock) and the metric lalo.search.index.lag.
- make reindex calling the Operations API as operator@lalo.test. Optional: the tools Compose profile (OpenSearch Dashboards) and make tools.

Deliverable: index visibility within 5 s; a version test for late events; make reindex with no search downtime; the reconciliation repair test; /ops/v1 rejects lalo realm tokens and is not in the public contract.

Write the plan to docs/m16_prs.md in the structure of docs/m4_prs.md: deliverable, baseline, where the code goes, PR order, numbered steps (for each step: the files to create or change, the key code, the tests, and a command that proves the step works), deliverable → test, and open questions. Mark every point where the TRD or PRD is unclear or where you suggest another design, and ask me instead of assuming. Stop after the plan and wait for me.
```

### Milestone 17: Member and message search

**Goal:** a member finds colleagues, and finds messages only in the conversations they are in now.

**Depends on:** 14 and 16.

**Scope:** `GET .../search/members` (prefix, fuzzy for small spelling errors), `GET .../search/messages` with filters,
highlight, sort and cursor paging, the access filter from `ConversationAccess` at query time (cap of 10,000 IDs, metric
`lalo.search.access.conversations`), query words and quotes (Should), the existing `search` rate limit,
`make seed SIZE=large`, a search k6 script with `local` and `staging` profiles, and F6 in `make smoke`. PRD
SRC-01…SRC-10, NFR-03, flow F6.

**Deliverable:**

- Extend F2 to verify that other members can find the newly joined invitee in member search.
- F6 works: `"release plan" from:@ines after:2026-11-01` returns only Acme Design messages from conversations Mehmet is
  in now.
- SRC-07 tests: after leaving a group, its messages disappear from the next search; after joining, old messages appear
  at once; system messages and other organizations never appear.
- With `make seed SIZE=large`, the k6 `local` search profile passes its sanity thresholds. The `staging` profile
  (50 searches per second, p95 under 500 ms) is committed and runs in P6.

**Prompt:**

```text
I work on the Lalo backend (repository lalo-backend): Java 25, Spring Boot 4.2, Spring Modulith 2.2, PostgreSQL 18, Keycloak 26.8, OpenSearch 3.6, Valkey 9, Maven. Read AGENTS.md first, then docs/TRD-v3.md sections 6.4 (Search, Chat: ConversationAccess), 8.9 (query), 9.1 (pagination), 9.2 (search endpoints), 9.6, 11.3, 11.4, 12.4, 14.8 (make seed SIZE=large), 15.2, 18.1 (TR-10), ADR-020 (only in TRD section 19), and docs/PRD-v3.md SRC-01 to SRC-10, NFR-03 and flow F6. Check the current code and docs/m16_prs.md before you plan, and reuse what exists. Milestones 1–4 and 6–16 are merged. Platform work is postponed until after milestone 21 (development guide v2): there is no staging. Prove everything with make verify and the local stack, and record what the platform must provide later in docs/platform-handoff.md.

Milestone 17: member and message search.
- GET /v1/orgs/{orgId}/search/members: prefix search on full name, display name and email, fuzziness AUTO (SRC-01, SRC-08), only active members. All members can match email. Return email only to Owners and Admins and omit email highlights for Members (TRD 11.3).
- GET /v1/orgs/{orgId}/search/messages with q, from, with, conversationId, before, after, sort (relevance or date) and cursor paging; highlight with 120-character fragments; each hit has conversationId and seq.
- The access filter of TRD 8.9: ConversationAccess.activeConversationIds on every search, intersected with the conversation filters, always applied on the server together with org_id; an empty list returns an empty page without an OpenSearch call; cap of 10,000 IDs and the metric lalo.search.access.conversations.
- Query parsing for quotes and from:, before:, after: (SRC-09) with simple_query_string.
- The search rate-limit policy from milestone 3 (30/min per user, member and message search combined).
- make seed SIZE=large, and a k6 search script with two profiles: local (sanity check) and staging (50 searches/s, p95 under 500 ms, run later in P6).
- Add F6 to make smoke.

Deliverable: F6 works; SRC-07 tests for leave, join, system messages and other organizations; the k6 local profile passes with SIZE=large; the staging profile is committed.

Write the plan to docs/m17_prs.md in the structure of docs/m4_prs.md: deliverable, baseline, where the code goes, PR order, numbered steps (for each step: the files to create or change, the key code, the tests, and a command that proves the step works), deliverable → test, and open questions. Mark every point where the TRD or PRD is unclear or where you suggest another design, and ask me instead of assuming. Stop after the plan and wait for me.
```

## M5 Hardening (milestones 18–21)

In v2, the backend half of the PRD's M5 ends with the product-ready gate (21). The other half (load tests at the Phase
1 target, game days, restore drills, penetration test, beta) is in Part B.

### Milestone 18: Operations API and account lifecycle

**Goal:** a Platform Operator disables an account, and all its sessions and connections end within 5 minutes.

**Depends on:** 13 and 16 (the Operations API security comes from 16).

**Scope:** the Keycloak admin client `lalo-backend-admin` (`IdentityAdmin`) in the local realm,
`POST /ops/v1/users/{id}/disable` (disable in Keycloak, end sessions, `identity_link` DISABLED, `AccountDisabled`),
Organizations marks the profile, Realtime sends `session.revoked` and closes sockets, list and resubmit failed event
publications, suspend an organization (OPS-06, Should), and a security audit entry for every operations action. PRD
ID-12, ID-13, OPS-05, OPS-06.

**Deliverable:**

- A test: after disable, the refresh token fails, the next API call is rejected, and the WebSocket gets
  `session.revoked` and closes, all within 5 minutes.
- `GET /ops/v1/event-publications?status=FAILED` lists a purpose-failed publication, and the resubmit call completes it.
- Every operations action writes a security audit entry.
- `docs/platform-handoff.md` lists the `lalo-backend-admin` client, its roles and its secret.

**Prompt:**

```text
I work on the Lalo backend (repository lalo-backend): Java 25, Spring Boot 4.2, Spring Modulith 2.2, PostgreSQL 18, Keycloak 26.8, OpenSearch 3.6, Valkey 9, Maven. Read AGENTS.md first, then docs/TRD-v3.md sections 6.4 (Identity, Organizations and Users, Realtime), 6.5 (AccountDisabled, event publication settings, resubmission job), 9.1 (OpenAPI: the internal operations group), 9.2 (Operations API), 10.2, 10.5, 12.1, 12.5, 12.8, 14.7, 15.3 (event processing), and docs/PRD-v3.md ID-12, ID-13, OPS-05 and OPS-06. Check the current code and docs/m17_prs.md before you plan, and reuse what exists. Milestones 1–4 and 6–17 are merged (at least 13 and 16). Platform work is postponed until after milestone 21 (development guide v2): there is no realm code outside dev/. Prove everything with make verify and the local stack, and record what the platform must provide later in docs/platform-handoff.md. Suspended organizations (OPS-06): <product decision, or "none yet">.

Milestone 18: Operations API and account lifecycle.
- IdentityAdmin with the Keycloak admin client lalo-backend-admin (confidential, service account with only manage-users and view-users). Add or check the client in dev/keycloak/import; the secret comes from configuration. Record the client, its roles and the secret in docs/platform-handoff.md.
- POST /ops/v1/users/{userId}/disable: disable the Keycloak account, end its sessions, set identity_link to DISABLED, publish AccountDisabled. Organizations marks the profile; Realtime sends session.revoked and closes the sockets. The listeners are idempotent.
- Failed event publications: list and resubmit through /ops/v1, using Spring Modulith's FailedEventPublications and the limits of TRD 6.5.
- Suspend an organization (OPS-06, Should): propose the API behavior for members of a suspended organization and ask me.
- A security audit entry for every operations action.

Deliverable: a test that proves all sessions and sockets end within 5 minutes after disable; failed publications can be listed and resubmitted; audit entries exist; the admin client is in docs/platform-handoff.md.

Write the plan to docs/m18_prs.md in the structure of docs/m4_prs.md: deliverable, baseline, where the code goes, PR order, numbered steps (for each step: the files to create or change, the key code, the tests, and a command that proves the step works), deliverable → test, and open questions. Mark every point where the TRD or PRD is unclear or where you suggest another design, and ask me instead of assuming. Stop after the plan and wait for me.
```

### Milestone 19: Observability and production settings in the application

**Goal:** the application emits every signal that the platform will collect, and runs safely with the profile `prod`.
Everything is checked locally.

**Depends on:** 15 and 17 (earlier milestones add the metrics; this one completes and checks them).

**Scope:** all metrics of TRD 15.2 with the right names, types and tags; the log fields of TRD 15.1 (`traceId`,
`orgId`, `userId`, `conversationId`, no personal data); Micrometer Tracing with an OTLP exporter that is off unless
configured, and Spring Modulith observability for module calls and events; a Prometheus endpoint on the management
port; health groups for liveness and readiness, with Valkey outside both and reported separately (TRD 13.3); graceful
shutdown with readiness going down first (TRD 13.6); a test that proves the `prod` profile settings; the local
`observability` Compose profile (`grafana/otel-lgtm`) with `make observability`. PRD OPS-03 (application part), NFR-11.

**Moved to Part B (P4):** the OTel Collector and tail sampling, Prometheus scraping, Grafana dashboards, alert rules
with `promtool` tests, and synthetic probes. v1 had these in milestone 19.

**Deliverable:**

- Locally with `make observability`: one send request shows a trace through the modules and the after-commit
  listeners, and local Grafana shows every metric of TRD 15.2.
- Tests: liveness and readiness stay UP while Valkey is stopped, and the Valkey health is DOWN in its own indicator; on
  SIGTERM, readiness goes DOWN first, in-flight requests finish and WebSocket clients get `server.shutdown`; with the
  `prod` profile, Flyway does not run at startup, API docs and Swagger UI are off, logs are JSON, Actuator exposes only
  the agreed endpoints and `LocalProfileGuard` is not active.
- A metric catalog test checks the names, types and tags of TRD 15.2.
- `docs/platform-handoff.md` lists the ports, health groups, metrics endpoint and OTLP settings.

**Prompt:**

```text
I work on the Lalo backend (repository lalo-backend): Java 25, Spring Boot 4.2, Spring Modulith 2.2, PostgreSQL 18, Keycloak 26.8, OpenSearch 3.6, Valkey 9, Maven. Read AGENTS.md first, then docs/TRD-v3.md sections 4.3 (runtime insight), 7.5, 9.6 (Valkey outage), 12.8, 13.3, 13.6, 14.2, 14.7, 14.10, 14.12, 14.13, 15 (all), ADR-015 (the Backend part: Micrometer with the OpenTelemetry bridge, OTLP), and docs/PRD-v3.md OPS-03, NFR-01 to NFR-04 and NFR-11. Check the current code and docs/m18_prs.md before you plan, and reuse what exists. Milestones 1–4 and 6–18 are merged. Platform work is postponed until after milestone 21 (development guide v2): there is no Kubernetes and no observability platform. This milestone covers only what lives in the application and the local environment. The OTel Collector, Prometheus scraping, dashboards, alert rules and synthetic probes are in P4. Record what the platform must provide in docs/platform-handoff.md.

Milestone 19: observability and production settings in the application.
- Check that every metric in TRD 15.2 exists with the right name, type and tags; add the missing ones; add a metric catalog test.
- Log fields of TRD 15.1 through MDC, and keep the privacy tests green at production INFO and local DEBUG.
- Micrometer Tracing with the OpenTelemetry bridge and an OTLP exporter that is off unless configured; Spring Modulith observability for module calls and events.
- The Prometheus registry on the management port. Propose the Actuator exposure for the prod profile (TRD 15.2 keeps the default at health) and ask me.
- Health groups for Kubernetes probes (TRD 13.3): liveness and readiness without Valkey, and a separate Valkey indicator. Propose where PostgreSQL, OpenSearch and Keycloak belong and ask me.
- Graceful shutdown (TRD 13.6): readiness goes down first, HTTP requests drain, WebSockets close with server.shutdown (milestone 13).
- A test for the prod profile: Flyway does not run at startup (TRD 7.5), API docs and Swagger UI are off, logs are JSON, Actuator exposure is limited, LocalProfileGuard is not active, and the packaged application has no Docker Compose support (TRD 14.13).
- The optional Compose profile observability (grafana/otel-lgtm) and make observability (TRD 14.2, 14.10). Propose how the local Grafana gets the metrics (scrape the management port, or OTLP metrics only in local) and ask me.
- Record ports, health groups, the metrics endpoint and OTLP settings in docs/platform-handoff.md.

Deliverable: a local trace of a send request across modules and listeners; local Grafana with every TRD 15.2 metric; tests for health groups with Valkey down, graceful shutdown and the prod profile; the metric catalog test; the handoff entries.

Write the plan to docs/m19_prs.md in the structure of docs/m4_prs.md: deliverable, baseline, where the code goes, PR order, numbered steps (for each step: the files to create or change, the key code or configuration, the tests, and a command that proves the step works), deliverable → test, and open questions. Mark every point where the TRD or PRD is unclear or where you suggest another design, and ask me instead of assuming. Stop after the plan and wait for me.
```

### Milestone 20: Data lifecycle and Should items

**Goal:** deliver the three data lifecycle requirements that PRD 0.3 made Must, then the Should requirements that the
product owner picks for the beta. Each item is its own small milestone.

**Depends on:** required items: 15 (organization exit) and 18 (`IdentityAdmin`), plus 16 for the Search side. Should
items: the milestones of the module each item touches. The product owner orders the Should list.

**Required items (Must since PRD 0.3; milestone 21 needs them):**

- USR-06 delete own account: background job, `MemberRemoved` with ACCOUNT\_DELETED in every organization, profile
  anonymization and address release, Keycloak account deletion, "Deleted user" before "Removed member" in Chat
  (TRD 6.4, 7.2, 7.6). Needs the answer to PRD Q11 (last Owner).
  For each membership use the existing §8.8 writer lock. Repeat the milestone 11 send race
  with account deletion as the cause of exit.
- USR-07 data export: background job for profile, memberships and sent messages; status and download endpoints that
  the plan proposes (TRD 9.2, 12.8).
- GRP-24 purge closed groups 30 days after `closed_at`: the `chat.closed_groups_due` function, the ShedLock job,
  DELETE grants on the Chat parents, `GroupPurged` and its Search listener (TRD 6.4, 7.5, 7.6).

**Should items (candidates):** ORG-11 add a member directly, ORG-12 domain verification by DNS TXT, ORG-13 delete an organization with
30-day grace and purge in every module, ORG-14 shareable invite links, ID-14 TOTP and ID-15 passkeys (Keycloak
configuration in the local realm, recorded in `docs/platform-handoff.md`). GRP-19, CHT-14, CHT-15, SRC-08, SRC-09,
SRC-10 and OPS-06 are already in earlier milestones.

**Deliverable:** for each item, tests for every rule in the requirement, isolation cases for new endpoints and an
updated `dev/http` request. The PRD open questions that the item depends on are answered first: Q11 for USR-06. Q3 is
answered. Q7 is open, so USR-06 and USR-07 follow the interim privacy baseline (TRD 12.8).

**Prompt** (one session per item):

```text
I work on the Lalo backend (repository lalo-backend): Java 25, Spring Boot 4.2, Spring Modulith 2.2, PostgreSQL 18, Keycloak 26.8, OpenSearch 3.6, Valkey 9, Maven. Read AGENTS.md first, then the PRD requirement <requirement ID, for example ORG-13> in docs/PRD-v3.md, the open questions it depends on in PRD section 15, and every TRD section that mentions it (search docs/TRD-v3.md for the ID and for the endpoint). Check the current code and the latest docs/m<N>_prs.md before you plan, and reuse what exists. Milestones 1–4 and 6–19 are merged. Platform work is postponed until after milestone 21 (development guide v2): Keycloak configuration goes only into dev/keycloak/import. Prove everything with make verify and the local stack, and record what the platform must provide later in docs/platform-handoff.md. Product decisions for this item: <answers to the open questions, or "none yet">.

Milestone 20, item <requirement ID>: implement this requirement completely: API, data, events to other modules, emails if any, Keycloak configuration if any, realtime events if any, search changes if any, and the security audit entries.

Deliverable: tests for every rule in the requirement, isolation cases for new endpoints, dev/http requests, and the handoff entries.

Write the plan to docs/m20_<requirement ID>_prs.md in the structure of docs/m4_prs.md. List the product questions that are still open before you plan. Mark every point where the TRD or PRD is unclear or where you suggest another design, and ask me instead of assuming. Stop after the plan and wait for me.
```

### Milestone 21: Product-ready gate

**Goal:** prove with evidence that every Must requirement that a local environment can prove is met, and hand a
complete, documented product to the platform phase.

**Depends on:** 6–19, the required items of 20 (USR-06, USR-07, GRP-24) and the Should items of 20 chosen for the beta.

**Scope:**

- A requirement-to-test traceability report generated from test names. It lists every Must requirement with its
  passing tests. Requirements that only staging or production can prove (OPS-01 to OPS-04, and the targets of NFR-01
  to NFR-07, NFR-09 and NFR-12) are listed as "P6" with the planned check.
- A full local acceptance run on a clean environment: `make reset`, `make up`, `make run`, `make seed`, then
  `make smoke` for F1 to F7.
- The onboarding targets: first clone to first API call in 30 minutes or less (NFR-16), and `make verify` in 15
  minutes or less on a laptop (QA-13).
- Security checks in the build: SpotBugs with Find Security Bugs in `make verify` (TRD 12.9), and an OWASP ZAP baseline
  scan against the local Backend.
- A local performance baseline: run the k6 `local` profiles of milestones 13, 15 and 17 and record the numbers.
- The public contract is ready for its first release: the production problem type base, one short page per error code
  (TRD 9.4), the WebSocket event protocol document, and no oasdiff findings. Assign explicit, stable,
  unique `operationId` values and check them in the build before first release ([Q16](m10_prs.md#design-decisions)).
- A complete and reviewed `docs/platform-handoff.md`: configuration properties and secrets, realm settings and clients
  to port (local-only items marked), ports, health groups, metrics and OTLP, Flyway roles and grants, the OpenSearch
  user and its index rights, SMTP, Valkey, resource use measured locally (heap, connections, pool), and open risks for
  Part B.

**Deliverable:**

- The traceability report has no Must gaps, except the listed P6 items.
- The log of the clean local acceptance run, with timings for NFR-16 and QA-13.
- `make verify` includes SpotBugs with Find Security Bugs; the ZAP baseline report has no high findings.
- A reviewed `docs/platform-handoff.md`. When it is accepted, Part B starts.

**Prompt:**

```text
I work on the Lalo backend (repository lalo-backend): Java 25, Spring Boot 4.2, Spring Modulith 2.2, PostgreSQL 18, Keycloak 26.8, OpenSearch 3.6, Valkey 9, Maven. Read AGENTS.md first, then docs/Lalo_backend_Phase_1_development_guide_v2.md (Part B), docs/platform-handoff.md, docs/TRD-v3.md sections 3.1, 9.1 (OpenAPI and compatibility), 9.4, 12.9, 14 (all), 17, 18.1, and docs/PRD-v3.md sections 3, 7 (all Must items), 10 and 12. Check the current code, the test suites and all docs/m*_prs.md files before you plan. Milestones 1–4 and 6–19, the required items of milestone 20 (USR-06, USR-07, GRP-24) and its chosen Should items are merged. Platform work is postponed until this milestone passes: there is no CI or staging. Production problem type base: <URL, or "propose one">.

Milestone 21: product-ready gate.
- A traceability report that maps every Must requirement ID to the tests whose names contain it, lists the gaps, and marks the requirements that only staging or production can prove (OPS-01 to OPS-04; the targets of NFR-01 to NFR-07, NFR-09 and NFR-12) with their planned Part B check. Propose a make target.
- A full acceptance run on a clean local environment: make reset, make up, make run, make seed, make smoke for F1 to F7. Measure the onboarding time (NFR-16) and the make verify time (QA-13), and fix or report misses.
- SpotBugs with Find Security Bugs in make verify (TRD 12.9), with a reviewed exclusion file; an OWASP ZAP baseline scan against the local Backend; fix high findings.
- Run the k6 local profiles of milestones 13, 15 and 17 and record the numbers as a baseline.
- Prepare the public contract for its first release: the production problem type base, one short page per error code (TRD 9.4), a complete WebSocket event protocol document, explicit stable operation IDs with uniqueness checks, no oasdiff findings.
- Complete and review docs/platform-handoff.md so that Part B can start from it alone.

Deliverable: the traceability report without Must gaps (except the listed Part B items); the clean acceptance log with timings; SpotBugs in make verify and a ZAP report without high findings; the local k6 baseline; a reviewed docs/platform-handoff.md.

Write the plan to docs/m21_prs.md in the structure of docs/m4_prs.md: deliverable, baseline, PR order, numbered steps (for each step: what to build or run, the tools and scripts, how to measure, and the pass criteria), deliverable → test, and open questions. Mark every point where the TRD or PRD is unclear or where you suggest another approach, and ask me instead of assuming. Stop after the plan and wait for me.
```

---

# Part B: platform and beta (milestones P1–P6)

Part B starts after milestone 21. It is planned at scope level now. Refine each P milestone when Part B starts, with
the prompt template at the end of this part, because the details depend on the hardware, the Git server and the team
at that time. The main inputs are `docs/platform-handoff.md`, TRD sections 12, 13 and 15, and ADR-012 to ADR-018.

A change to a tool choice in an accepted ADR (for example GitHub Actions instead of Forgejo) needs a new ADR that
supersedes the old one, and a TRD changelog entry.

### P1: Operations cluster, secrets and delivery tools

**Goal:** the tools that build, sign, store and deploy Lalo, and the secrets store, run on their own operations
cluster.

**Depends on:** 21.

**Carried over from:** v1 milestone 5; TRD changelog 0.3.4.

**Scope:** the decision on the Git server and CI (open question); size and build the 3-node operations cluster
(ADR-013, TQ-04); OpenBao with static auto-unseal, one KV mount per environment, Kubernetes auth per cluster, the file
audit device and a daily Raft snapshot (ADR-016); operator sign-in through `lalo-ops` with MFA once Keycloak runs (P3);
External Secrets Operator and the SOPS bootstrap secrets; the Git server with runners, Harbor, Argo CD and Renovate
(ADR-018); a check that cosign can sign with the OpenBao transit engine (otherwise the key stays in KV).

**Deliverable:**

- Argo CD syncs a test application from Git.
- An `ExternalSecret` in a test namespace receives a value from OpenBao; OpenBao unseals itself after a pod restart.
- Harbor accepts and scans a test image; Renovate opens a test update.

**Read when refining:** TRD 5.1, 13.2, 13.3; ADR-013, ADR-016, ADR-018; `docs/platform-handoff.md`.

### P2: CI pipeline and signed image

**Goal:** every merge is built, tested, scanned, signed and ready to deploy.

**Depends on:** P1.

**Carried over from:** v1 milestone 5; TRD 13.5 and 14.13.

**Scope.** Implement TRD §13.5 steps 1–8. Keep the coverage of local `make verify` across steps 1–5.
Run `make isolation` in step 4 and exclude its tag from ordinary test runs with `-DexcludedGroups=isolation`.
Step 6 adds dependency scanning to SpotBugs from milestone 21. Build the [Jib image](trd/technology/jib.md),
push it to Harbor, scan with Trivy, sign with cosign and update the dev GitOps tag.

Enforce TRD §14.13 in CI. Reject the `local` profile in manifests, direct grants and `lalo-dev-cli` outside
`dev/`, and `lalo-smoke` outside staging. The release job publishes `api/openapi.json` and updates
`api/released/openapi.json`. Renovate updates `compose.yaml` and `TestImages` together (TR-11).
Phase 1 needs no packaging for self-installed customers (PRD Q1, TRD TC-07).

**Deliverable:**

- A merge to `main` produces a signed, scanned image in Harbor and a GitOps commit for dev.
- The CI guards fail on purpose-made bad input.
- A release run updates the released contract, and the next oasdiff check compares against it.

**Read when refining:** TRD 9.1 (OpenAPI and compatibility), 12.9, 13.5, 14.13; ADR-018;
`docs/trd/technology/jib.md`.

### P3: Dev and staging environments

**Goal:** Lalo runs in dev and staging with the production topology of TRD 13 (smaller in staging), and the M1 flows
pass there.

**Depends on:** P2.

**Carried over from:** v1 milestones 5 and 10; the milestone 3 and 4 follow-ups listed above.

**Scope:** RKE2 clusters and the namespaces of TRD 13.3, NetworkPolicies and the image signature policy;
CloudNativePG clusters `pg-lalo` (roles `lalo_owner` and `lalo_app` without `BYPASSRLS`) and `pg-keycloak`; the
Keycloak Operator with realms `lalo` and `lalo-ops` as code (`keycloak-config-cli`), ported from the realm list in
`docs/platform-handoff.md` without local-only items; the OpenSearch operator with `analysis-icu`, the security
plugin, TLS and the Backend user limited to `lalo-*` indexes; Valkey with Sentinel; Traefik with the Gateway API: TLS,
WebSocket, per-IP limits (TRD 9.6), the 65,536-byte body limit (TRD 12.7) and only verified forwarded-header sources
(TRD 13.3); Backend manifests with profile `prod`, probes from the health groups of milestone 19, non-root, read-only
file system, resources, PodDisruptionBudget, autoscaling, and the management port not routed; the Flyway migration Job
as an Argo CD PreSync hook (TRD 7.5); the Postfix relay with Rspamd DKIM, SPF, DMARC and PTR records (ADR-017); secrets
through External Secrets Operator; optionally the local `edge` Compose profile with Traefik (TRD 14.2).

**Deliverable:**

- In staging: `/actuator/health/readiness` is UP, and `make smoke` against staging passes F1 and F2 with the staging-only
  public `lalo-smoke` client (PKCE S256) and internal Mailpit. Pin HTTPS destinations and the reserved
  smoke domain in the runner allowlist. Route both senders through Postfix. A separate nightly job
  removes expired smoke accounts by run and domain. See [TRD §14.8](TRD-v3.md#148-test-accounts-and-sample-data).
- The management port and the Keycloak admin console cannot be reached through the edge.
- The edge rejects a 65,537-byte body; a forged `X-Forwarded-For` does not change the rate-limit identity.
- A rolling update with a schema migration has no failed requests (TRD 13.6).

**Read when refining:** TRD 7.4, 7.5, 9.6, 11.5, 12.1, 12.5, 12.6, 12.7, 13 (all), 14.13; ADR-012, ADR-013, ADR-014,
ADR-017; `docs/platform-handoff.md`.

### P4: Observability platform

**Goal:** on-call engineers see health, errors, latency and usage, and get alerts before users notice problems.

**Depends on:** P3.

**Carried over from:** v1 milestone 19; ADR-015.

**Scope:** the OTel Collector gateway with tail sampling (TRD 15.1); the Prometheus agent with `ServiceMonitor` and
`PodMonitor` resources for the Backend management port, CloudNativePG, OpenSearch, Valkey, Traefik, Keycloak,
kube-state-metrics and node exporter; Prometheus (2 replicas) and Alertmanager (3 replicas) on the operations cluster;
Loki and Tempo in monolithic mode with their own Garage; Grafana with `lalo-ops` sign-in; dashboards and
`PrometheusRule` files for TRD 15.3 (burn-rate SLO alerts, event age and attempts, missing-data checks) with `promtool`
tests; synthetic probes (a probe organization with three users, one DM and one group, every 30 s); OpenBao audit logs
in Loki with 1-year retention.

**Deliverable:**

- `promtool test rules` passes for each SLO and event alert, including missing readings.
- Grafana shows every metric of TRD 15.2 from staging, and a staging trace shows module calls and listeners.
- The synthetic probe reports DM and group delivery time and search success every 30 s.
- A test alert reaches the on-call channel.

**Read when refining:** TRD 13.2, 15 (all), 16.1; ADR-015, ADR-016 (audit); `docs/platform-handoff.md`.

### P5: Backups and recovery

**Goal:** Lalo data can be restored to a point in time, and the search index can be rebuilt, within NFR-06.

**Depends on:** P3 (can run beside P4).

**Carried over from:** v1 milestone 21; TRD 13.4; ADR-014.

**Scope:** Garage (3 nodes) in the second site; CloudNativePG WAL archiving and daily base backups
(`archive_timeout` = 5 min); daily OpenSearch snapshots; the weekly restic copy to an append-only offline server; backup
encryption keys in OpenBao (TRD 12.6); restore of OpenBao Raft snapshots; the disaster-recovery runbook (TRD 13.4).

**Deliverable:**

- A point-in-time restore of `pg-lalo` into staging meets the RPO, and the restore time is recorded against NFR-06.
- A full search rebuild through the Operations API is measured.
- An OpenBao restore works, and the disaster-recovery runbook is tried once from start to end.

**Read when refining:** TRD 3.1 (QA-05, QA-06), 12.6, 13.4; ADR-014, ADR-016.

### P6: Beta readiness and production launch

**Goal:** prove with evidence from staging that the NFR targets are met, then start the private beta in production.

**Depends on:** P4 and P5.

**Carried over from:** v1 milestones 10, 13, 15, 17 and 21; TRD changelog 0.3.2 and 0.3.3.

**Scope:** `make smoke` for F1 to F7 after each staging deployment; the k6 `staging` profiles of milestones 13, 15 and
17, then the Phase 1 target of TRD 17 (20,000 WebSockets, 500 messages/s with 40% in groups of 3 to 100 members,
50 searches/s, 1-hour soak); validation of the resubmission lease and the Hikari budget under load (TRD 6.5, TQ-07);
game days (Backend pods, PostgreSQL failover, Valkey failover, loss of one OpenSearch node) that check that sent message
IDs equal stored IDs and that no FAILED publications stay after recovery; the nightly OWASP ZAP baseline against
staging; the external penetration test; on-call runbooks for the P4 alerts; the production cluster (TRD 13.2) and the
first production rollout with manual approval; the first public contract release.

**Deliverable:**

- Load, soak and resilience reports from staging meet NFR-01 to NFR-07, with no lost messages and no FAILED event
  publications after recovery.
- The P5 restore report meets NFR-06; penetration test findings rated high or critical are fixed.
- Production runs the release, and the private beta starts.

**Read when refining:** TRD 6.5, 12.9, 13.2, 13.6, 15.3, 16.1, 17, 18.1, 18.2; PRD sections 10, 11 and 12 (M5).

### Prompt template for P milestones

```text
I am a platform engineer on the Lalo backend (repository lalo-backend). The product is feature-complete and passed the product-ready gate (milestone 21) on the local environment. Read AGENTS.md first, then docs/platform-handoff.md, docs/Lalo_backend_Phase_1_development_guide_v2.md (Part B, milestone <P-number>) and the sections listed under "Read when refining" for this milestone. Check the current repository and the earlier P plans before you plan. Merged so far: <P milestones>. Our infrastructure today: <hardware, clusters, Git server and CI, registry, what already runs>.

Milestone <P-number>: <title>.
<paste the scope of the milestone, with your changes>

Deliverable: <paste the deliverable bullets>.

Write the plan to docs/<p-number>_prs.md in the structure of docs/m4_prs.md: deliverable, baseline, PR order, numbered steps (for each step: the files or resources to create or change, the key configuration, how to test it, and a command or check that proves the step works), deliverable → test, and open questions. Mark every point where the TRD is unclear or where you suggest another design, and ask me instead of assuming. A change to a tool choice in an accepted ADR needs a new ADR. Stop after the plan and wait for me.
```

---

## Open questions to settle

These decisions block a milestone if nobody makes them in time. The first column is the latest milestone that can
start without the answer.

| Needed by | Question | Source | Owner |
|---|---|---|---|
| 6 | **Answered 15 December 2026.** Sessions end after 7 days idle or 30 days at most. | PRD Q6, ID-03, TRD 12.1 | Product, security |
| 7 | **Answered 14 December 2026.** Identity polls Keycloak user and admin events every minute with a separate read-only service account. [Q1–Q2](m7_prs.md#design-decisions) | [TRD §12.8](TRD-v3.md#128-audit-and-privacy), PRD ID-13 | Tech lead |
| 8 | **Answered 14 December 2026.** Only Owners and Admins see email in lists and search results. All members can search by email under SRC-01. [Q1](m8_prs.md#design-decisions) | PRD Q4 | Product |
| 9 | **Answered 14 December 2026.** [Q1–Q17](m9_prs.md#design-decisions) cover invitation permissions, limits, link handling, delivery, seed and F2. | [TRD §8.2](TRD-v3.md#82-invitation-create-and-accept) | Tech lead |
| 10 | **Answered 14 December 2026.** Use real Keycloak registration and email verification for both users. Local tokens use `lalo-dev-cli` or PKCE. Staging uses `lalo-smoke` with PKCE and internal Mailpit. [Q11–Q15](m10_prs.md#design-decisions) | [TRD §14.8](TRD-v3.md#148-test-accounts-and-sample-data), [§14.13](TRD-v3.md#1413-rules-that-keep-local-settings-local) | Tech lead |
| 11 | **Answered 14 December 2026, updated 15 December 2026.** [Q1–Q18](m11_prs.md#design-decisions) cover Chat storage, DM access, sends, history, isolation and seed data. Send limits follow in 12. | [TRD §8.3](TRD-v3.md#83-send-a-message-dm-or-group), [§9.2](TRD-v3.md#92-endpoints-phase-1) | Tech lead |
| 12 | **Answered 15 December 2026.** [Q1–Q14](m12_prs.md#design-decisions) cover summaries, private read state, edits, deletion, quotas, seed and events. | PRD Q5, CHT-11, [TRD §9.2](TRD-v3.md#92-endpoints-phase-1) | Product, design |
| 14 | **Answered 15 December 2026.** 100 is the default group limit; Platform Operators can change it. Purge closed groups 30 days after they close (GRP-24, milestone 20). | PRD Q10, Q2, TQ-05 | Product, legal |
| 16 | **Answered 15 December 2026.** No self-installed edition in Phase 1. Keep the option open (TRD TC-07). | PRD Q1, TQ-03 | Product, leadership |
| 18 | What do members of a suspended organization see? | PRD OPS-06 | Product |
| 18 | ID-12 is planned for M1 in the PRD, but it needs Realtime (milestone 13) and the Operations API security (milestone 16). Accept the later date? | PRD 12 | Product |
| 20 | **Answered 15 December 2026.** Keep the messages and show "Deleted user". Remove the user from all organizations and groups. | PRD Q3, USR-06 | Product, legal |
| 20 | What happens when the last Owner deletes their account? Proposal: the ORG-10 rule. | PRD Q11, USR-06 | Product |
| 20 | **Still open (legal review).** Which laws (for example GDPR) apply to the first customers? Until then, build to the interim privacy baseline. | PRD Q7, NFR-11, TRD 12.8 | Legal, product |
| 21 | Which stable HTTPS URL is the production problem type base, and where do the error code pages live? | TRD 9.4, changelog 0.3.1 | Tech lead |
| 21 | When do we cut the first public contract release (the first real `api/released/openapi.json`)? | TRD 9.1 | Product, tech lead |
| P1 | The TRD and ADR-018 name Forgejo, Harbor and Argo CD, but the remote repository is on GitHub. Which Git server and CI do we use? A change needs a new ADR that supersedes ADR-018. | TRD 13.5, ADR-018 | Platform, tech lead |
| P1 | Hardware vendor and sizing, including the 3-node operations cluster. | TQ-04, changelog 0.3.4 | Platform |
| P3 | Confirm that the management port (Actuator) is never routed through the edge, because the security configuration allows `/actuator/**` without a token. | TRD 13.3 | Platform |
| P6 | What staging capacity and tools do we have for load tests and game days? | TRD 17 | Platform |

## Documents updated with this plan

The milestone numbers 6–21 did not change, but some TRD sentences pointed to the wrong place. TRD revision 0.3.5
(13 December 2026) moved them. See the [TRD changelog](TRD-changelog.md) for the full entry.

| Document and section | Old text | New target | Status |
|---|---|---|---|
| TRD "How to read this document" | — | Says where milestone numbers come from and what P1–P6 mean | Done in 0.3.5 |
| TRD 12.7 | "Apply the same limit at Traefik in milestone 5." | P3 | Done in 0.3.5 |
| TRD 13.3 | "In milestone 5, restrict public API ingress to Traefik …" | P3 | Done in 0.3.5 |
| TRD 15.1 | "Add exporters and collector tail sampling in milestone 19." | Exporter settings in milestone 19; collector and sampling in P4 | Done in 0.3.5 |
| TRD 15.2 | "Milestone 5 verifies management is unreachable …" | P3 | Done in 0.3.5 |
| TRD 15.2 | "Milestone 19 adds internal Prometheus scraping and alert rules." | Endpoint in milestone 19; scraping and alert rules in P4 | Done in 0.3.5 |
| TRD 15.3 | "Evaluate these alerts independently in milestone 19 …" | P4 | Done in 0.3.5 |
| TRD 13.5, 12.9 | Pipeline steps and "every build" or "every merge" checks | `make verify` runs steps 1–5 locally and is the merge gate until P2 adds CI. TRD 14.10 already says this, so the text stays. | Noted in the 0.3.5 changelog |
| ADR-015, ADR-016 (accepted) and TRD section 19 | References to milestones 5 and 19 | Accepted ADRs do not change. The 0.3.5 changelog maps milestone 5 to P1–P3 and the platform part of milestone 19 to P4. | Noted in the 0.3.5 changelog |
| PRD section 12 | Exit criteria in staging | Product decides whether to add the local and staging split of this guide | Open |
| PRD 0.3, TRD 0.3.12 | Open questions Q1–Q10 | Answers in PRD §15. TRD changes in the [0.3.12 changelog](TRD-changelog.md). Milestones 12, 14, 16, 20, 21 and P2 updated here | Done 15 December 2026 |
| `m11_prs.md` step 1.1 | V12 without `closed_at` | Add `closed_at`, its check and `conversation_closed_at_idx` to V12 (TRD 7.2) | Done in TRD 0.3.13 |
| Milestone 15 | Organization exit did not close an emptied group | Close it with `closed_at` (TRD 8.8 step 5) | Done in TRD 0.3.14 |
| Milestones 11, 14, 15 and 20 | Membership could end between a send check and commit | Order sends and exits with a shared organization lock and test both outcomes | Planned in [TRD 0.3.15](TRD-changelog.md#0315--2026-12-15) |
| Guide v1 | — | Optional: a line at the top that says v2 replaces it | Open |
