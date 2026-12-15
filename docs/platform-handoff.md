# Platform handoff

Everything that the platform phase (P1–P6) must provide. Part A milestones add lines; P milestones remove them
when done. "All environments" = dev, staging and production (P3 ports realm lines to keycloak-config-cli).
"Local only" = exists only in dev/ and compose.yaml and must never appear elsewhere (TRD 14.13).

"Staging only" means P3 supplies these settings for staging. Exclude them from production.

## Keycloak realm `lalo` (milestone 6)

| Setting | Value | Why | Scope |
|---|---|---|---|
| registrationAllowed, registrationEmailAsUsername, loginWithEmailAllowed | true | ID-01, ID-03 | All environments |
| duplicateEmailsAllowed / editUsernameAllowed | false / false | USR-05 | All environments |
| verifyEmail | true | ID-02 | All environments |
| resetPasswordAllowed; reset-credentials link lifespan | true; 1,800 s | ID-05 | All environments |
| Verification and email-change link lifespans | 86,400 s each | ID-02 | All environments |
| UPDATE_EMAIL required action | enabled | USR-03 | All environments |
| passwordPolicy | length(12), notEmail, notUsername, deny list | ID-06 | All environments |
| Deny-list file | local fixture, deployed environments use the reviewed list (Q13) | ID-06 | All environments (different file) |
| Brute force | LINEAR, 5 failures, +60 s to 900 s, reset 12 h, quick check 1 s / 60 s, temporary only | ID-07 | All environments |
| accessTokenLifespan / defaultSignatureAlgorithm | 300 s / RS256 | TRD 12.1 | All environments |
| revokeRefreshToken / refreshTokenMaxReuse | true / 0 | TRD 12.1 | All environments |
| ssoSessionIdleTimeout / ssoSessionMaxLifespan | 7 days / 30 days (Q1) | PRD Q6 | All environments |
| Offline sessions | No offline scope, idle 7 days, hard cap 30 days | PRD Q6 | All environments |
| Signing keys | RS256, rotate every 90 days with overlap | TRD 12.1 | All environments (runbook) |
| sslRequired | none locally; external or all elsewhere | TRD 12.6 | Local only (value) |
| smtpServer | Mailpit locally; Postfix relay elsewhere (ADR-017) | ID-02, ID-05 | All environments (different value) |
| Test users and passwords | six accounts | TRD 14.8 | Local only |
| Client lalo-dev-cli (password grant) | public, direct grants | TRD 14.8 | Local only |
| Clients lalo-web, lalo-mobile | public, code flow, PKCE S256, audience lalo-api, no offline_access (Q1) | TRD 12.1 | All environments (redirect URIs per environment) |
| MFA (TOTP, passkeys), Lalo theme | not configured yet | ID-14, ID-15 | All environments (milestone 20, later) |

## Keycloak realm `lalo-ops`

| Setting | Value | Scope |
|---|---|---|
| Realm and role | Enable lalo-ops with the lalo-operator role. Disable registration. | All environments |
| Passwords, lockouts, signing and token rotation | Match lalo, including the 300 s access token. | All environments |
| SSO and offline limits | 900 s idle and 28,800 s maximum. Enable the offline maximum and deny offline access. | All environments |
| MFA | Require MFA outside local development. | All environments |
| Operator exception | Disable MFA for the seeded operator. Allow lalo-dev-cli direct grants. | Local only |

## Keycloak server

Review this ignored file at milestone 21 and give a copy to P3. Keep secret values out of the handoff.

| Setting | Value | Scope |
|---|---|---|
| KC_HOSTNAME | Public base URL. Append /realms/lalo for the user issuer and /realms/lalo-ops for operators. Use HTTPS and require TLS outside local development. | All environments |
| Local hostname | http://localhost:8180 | Local only |
| UPDATE_EMAIL | Set max_auth_age to 0 for fresh authentication. Keycloak 26.8.2 needs no feature flag. Preserve the other required actions. | All environments |
| Client sessions | Inherit SSO limits (idle and maximum 0). Disable Remember Me. | All environments |
| Client scopes | Keep email and profile. Exclude offline_access from default and optional scopes. Map lalo-api only into access tokens for each user client. Disable implicit flow and direct grants outside the local CLI. | All environments |
| Redirects | Register exact callback URLs per client and environment. | All environments |
| Local callbacks | http://127.0.0.1:3000/callback for web and http://127.0.0.1:3001/callback for mobile | Local only |
| Password file | Mount lalo-denylist.txt read-only under /opt/keycloak/data/password-blacklists/. Security owns updates. Before deployment record the licensed common and compromised password source, revision, license, checksum and refresh owner. Never send passwords to a lookup service. | All environments |
| Local password file | Team-written common patterns in dev/keycloak/password-blacklists/ | Local only |
| SMTP | Use authenticated STARTTLS to Postfix outside development. Reference SMTP credentials in OpenBao (ADR-016 and ADR-017). | All environments |
| Test settings | Mailpit on port 1025, seeded users, operator CLI, bootstrap admin settings and disabled operator MFA | Local only |
| Language and branding | English login and email text. Add Lalo themes later. | All environments |
| Backend admin | Milestone 18 adds lalo-backend-admin with manage-users and view-users only. Reference its client secret in OpenBao. | All environments |

## Import checks for P3

| Setting | Value | Scope |
|---|---|---|
| Both realms | enabled and internationalizationEnabled true, supportedLocales and defaultLocale en | All environments |
| Both realms | bruteForceProtected true, permanentLockout false, maxTemporaryLockouts 0, bruteForceStrategy LINEAR, failureFactor 5 | All environments |
| Both realms | waitIncrementSeconds 60, maxFailureWaitSeconds 900, maxDeltaTimeSeconds 43200, quickLoginCheckMilliSeconds 1000, minimumQuickLoginWaitSeconds 60 | All environments |
| Both realms | clientSessionIdleTimeout and clientSessionMaxLifespan 0, rememberMe false, offlineSessionMaxLifespanEnabled true | All environments |
| Both realms | defaultOptionalClientScopes address, phone, microprofile-jwt. Set these explicitly on Lalo clients and use basic, profile, email, roles, web-origins and acr as defaults. | All environments |
| User realm | Set actionTokenGeneratedByUserLifespan.reset-credentials to 1800 and both .verify-email and .update-email to 86400. | All environments |
| User realm | Require first and last names. Keep the default password hash. | All environments |
| Local SMTP | mailpit:1025 with sender noreply@lalo.test | Local only |

## Backend configuration

| Property | Value | Scope |
|---|---|---|
| spring.security.oauth2.resourceserver.jwt.issuer-uri | public issuer of realm lalo; equals `iss` | All environments |
| spring.security.oauth2.resourceserver.jwt.jwk-set-uri | internal Keycloak base URL plus /realms/lalo/protocol/openid-connect/certs | All environments |
| Network | Backend → Keycloak internal service | All environments |

## Earlier milestones

All environments need a problem type base (LALO_API_PROBLEM_TYPE_BASE, production domain in milestone 21),
Valkey command/connect timeouts of 250 ms/1 s, private management port 8081, PostgreSQL max_connections ≥ 100
for the initial pool budget, lalo_owner for Flyway, lalo_app without BYPASSRLS and public.citext in lalo before V4.

## Keycloak security events (milestone 7)

| Setting | Value | Scope |
|---|---|---|
| Realm lalo | Enable stored LOGIN, LOGIN_ERROR and UPDATE_CREDENTIAL. Set eventsExpiration to 604800 seconds. Enable admin events and set adminEventsDetailsEnabled to false. Check expiry for both streams after deployment. Restrict access to Keycloak storage and logs, which can include personal data. | All environments |
| Event reader | Use a confidential service account for lalo-backend-events. Disable browser, implicit and password flows and full scope. Grant and scope only realm-management/view-events. Include basic, roles and kc-admin-api default scopes. Verify both reads succeed and user management and event deletion return 403. | All environments |
| Backend network | Set lalo.identity.events-client.server-url to the internal HTTPS Keycloak base. Allow the token endpoint and both Admin REST event reads. Preserve the public lalo issuer and check the admin audience. Connect within one second and complete each request within two seconds. | All environments |
| Credentials | Proposed OpenBao KV v2 path `<environment>/lalo/keycloak/backend-events`, field `client-secret`. Use External Secrets to populate `LALO_IDENTITY_EVENTS_CLIENT_CLIENT_SECRET`. Rotate independently of admin credentials. Roll the backend, check both scans, then retire the previous credential. | All environments |
| Storage | Budget seven days of user and admin events at peak rates plus indexes and cleanup headroom. Measure each stream separately in staging. Keep the two V7 checkpoints with the audit rows during backup and restore. | All environments |
| P4 monitoring | Poll every minute under keycloak-event-import. Alert per source on failed scans, missing or invalid readings, lalo.audit.import.lag over 300 seconds or any increase in lalo.audit.import.gaps. | All environments |
| Recovery | Check credentials, routing, retention and audit partitions. Restore connectivity and let the next run resume from each last complete window with five minutes of overlap. Never advance a checkpoint manually past a failure. Record any expired interval and investigate late commits beyond the overlap. If 10,001 or more events share a millisecond, investigate the source and recover the full set before resuming. | All environments |
| Local fixtures | Use the imported dev realm, its fixture credential and the localhost server on port 8180. Existing realms need the updated client and event settings before importing. | Local only |

## Audit storage and scheduling (milestone 7)

| Setting | Value | Scope |
|---|---|---|
| Schema | Apply V6 and V7 as lalo_owner. V6 creates last month, this month and the next three UTC months without a default partition. Keep parent and child tables and maintenance functions owned by lalo_owner after restore. Check comments and grants. | All environments |
| Permissions | Give lalo_app SELECT and INSERT on the parent, no direct child access, and SELECT, INSERT and UPDATE on the checkpoints. Grant EXECUTE only on the two parameterless SECURITY DEFINER wrappers in iam. Revoke PUBLIC execution. | All environments |
| Maintenance | Run at startup and daily at 03:17 UTC. Set lalo.audit.partitions.cron to `0 17 3 * * *`, lock-at-most-for to 5m and lock-at-least-for to 1m. ShedLock uses database time. Both DDL operations need an exclusive parent lock with a five-second timeout. | All environments |
| Retention | Restrict API reads to the last calendar year. Drop a month only once its exclusive upper bound is at or before that cutoff. Allow space for up to about 13 months. | All environments |
| P4 response | Alert when lalo.audit.partitions.ahead is below 2, missing or invalid. Allow ten minutes for gauge refresh. Check locks, bounds, ownership and privileges, then run iam.ensure_security_audit_partitions() and verify coverage. Missing partitions roll back audited actions. | All environments |

## Organizations (milestone 8)

| Property | Value | Scope |
|---|---|---|
| `lalo.organizations.max-invitations-per-day` | 500 by default, minimum 1. Count all new offers in the last 24 hours per organization. Resends and skips are free. | All environments |
| `lalo.organizations.max-members` | 10,000 by default, minimum 1. Count all active roles. Lowering the limit blocks new joins and rejoins without removing members. | All environments |
| Database | Apply V8 and V9 as `lalo_owner`. Grant `lalo_app` SELECT, INSERT and UPDATE only on `org.organization` and `org.membership`. No DELETE or TRUNCATE. | All environments |
| `lalo.rate-limits.policies.org-create` | Allow 10 new requests per user per hour. Check replay access first. Use Valkey for shared limits and replay storage. | All environments |

## Email and invitations (milestone 9)

| Setting | Value | Scope |
| --- | --- | --- |
| `spring.mail.host`, `spring.mail.port` | Internal Postfix relay address, port 587 with STARTTLS (ADR-017) | All environments (value per environment) |
| `spring.mail.username`, `spring.mail.password` | OpenBao KV v2 path `kv-<environment>/lalo/smtp/backend` via External Secrets Operator, fields `username` and `password`, injected as `SPRING_MAIL_USERNAME` and `SPRING_MAIL_PASSWORD`. Rotate without overlap gaps. | All environments |
| STARTTLS, authentication, server identity, timeouts | Required and on by default in `application.yaml`: connect 5 s, read 10 s, write 10 s. Do not override them outside `local`. | All environments |
| `spring.mail.ssl.bundle` | Trust bundle for the relay certificate if it comes from a private CA | All environments (if needed) |
| `lalo.mail.from` | `Lalo <no-reply@<mail domain>>`. SPF, DKIM and DMARC must align with the relay domain. | All environments |
| `lalo.mail.message-id-domain` | The mail domain | All environments |
| `lalo.invitations.link-base` | HTTPS URL of the app's invitation page per environment; the web app project confirms the path (Q4) | All environments |
| `lalo.organizations.max-invitations-per-day` | 500 by default, minimum 1 (ORG-16) | All environments |
| Database | Apply V10 and V11 as `lalo_owner`. `lalo_app` gets SELECT, INSERT and UPDATE only. | All environments |
| Network | Backend → relay on port 587 only | All environments |
| Relay | Accept mail only from the backend and Keycloak with authentication; DKIM signing; bounce handling (TR-05) | All environments (P3) |
| P4 monitoring | Track `lalo.email.sent` by template. Alert on any increase of `lalo.email.failed` and on FAILED invitation publications. The mail health indicator is off (Q15). | All environments |
| Mailpit | Mailpit v1.35.1, SMTP 1025 without authentication or TLS, web UI 8025 | Local only |
| Local links and sender | `http://127.0.0.1:3000/invite`, `Lalo <no-reply@lalo.test>` and Message-ID domain `lalo.test` | Local only |

## Isolation suites and smoke checks (milestone 10)

P2 runs the ordinary test step with `./mvnw verify -DexcludedGroups=isolation` and step 4
with `make isolation` (`./mvnw verify -Dgroups=isolation`). Both need Docker. Keep the
Keycloak, PostgreSQL, Valkey and Mailpit test images available. Check both Surefire and
Failsafe reports. Require both catalog tests, both nested suites and both negative test
classes exactly once across the steps. Archive each step’s reports separately.
Keep developer `make verify` unfiltered.

P3 and P6 run `make smoke` after staging deployment. Never run this job in production.
Use P4 synthetic probes there. Keep admin credentials off the smoke runner.

| Setting | Value | Scope |
| --- | --- | --- |
| Runner | JDK 25, Maven wrapper and repository. Connect over HTTPS to the API, public issuer and internal mailbox API. | Staging only |
| Target | Set `SMOKE_TARGET=staging` and all six overrides below. Add the exact approved API, issuer, mailbox base, reserved domain and callback to the reviewed SmokeTarget.STAGING set separately. The empty set rejects all staging runs. | Staging only |
| Client | Public `lalo-smoke`, code flow with S256 and one exact project-controlled HTTPS callback ending in /callback. The runner checks the redirect and never fetches it. Include the lalo-api audience. Disable direct grants and offline access. | Staging only |
| Relay | Route only the reserved smoke domain through the normal relay to restricted internal Mailpit. Include both Keycloak and backend mail. Keep messages and links out of logs. | Staging only |
| Theme and edge | Keep email as username, first and last names, verification and reset pages. Check form changes with SmokeIT. Pace Keycloak traffic within 10 requests per second per IP. | Staging only |
| Cleanup | Record the run ID before registration. A separate nightly job removes expired Keycloak users only for recorded runs in the reserved domain, including partial runs. Each complete run leaves two users, two profiles, an organization and an accepted invitation. Keep Lalo retention rules and use deletion APIs when available. | Staging only |
| Local services | Use the defaults below with the Compose realm, Mailpit and the local backend. | Local only |

| Variable | Local only | Staging only |
| --- | --- | --- |
| SMOKE_API | http://localhost:8080 | Approved HTTPS origin |
| SMOKE_ISSUER | http://localhost:8180/realms/lalo | Approved HTTPS issuer ending in /realms/lalo |
| SMOKE_MAILBOX | mailpit:http://localhost:8025 | mailpit: followed by the approved HTTPS origin |
| SMOKE_DOMAIN | smoke.lalo.test | Reserved staging domain |
| SMOKE_SIGNUP | lalo-web:http://127.0.0.1:3000/callback | lalo-smoke: followed by the exact HTTPS callback |
| SMOKE_TOKENS | password:lalo-dev-cli | pkce:lalo-smoke: followed by the same callback |
| SMOKE_TARGET | local | staging |

## Chat storage (milestone 11)

| Setting | Value | Scope |
| --- | --- | --- |
| Database | Apply V12–V14 as `lalo_owner`. Grant `lalo_app` SELECT, INSERT and UPDATE on the three Chat parent tables. Exclude direct partition access, DELETE and TRUNCATE. | All environments |
| Row-level security | Enable RLS without FORCE on the three parents and all 16 partitions. The app role owns none of these tables and has no `BYPASSRLS`. Check RLS flags, policies, ownership and grants after each restore in P5. | All environments |
| Connection pooler | Use session or transaction pooling if a pooler such as PgBouncer sits in front of PostgreSQL. Statement pooling breaks the transaction-scoped `lalo.org_id`. | All environments |
| Operator reads | Connect as `lalo_app` for routine reads. Run `BEGIN`, `SET LOCAL lalo.org_id = '<orgId>'`, the scoped query and `COMMIT` in the same transaction. | All environments |
| Partitions | `chat.message` has 16 hash partitions. Review ADR-004 and plan a migration before changing the count. | All environments |

## Chat lists, read state, edit and delete (milestone 12)

| Setting | Value | Scope |
| --- | --- | --- |
| Shared rate limit | Sends, edits and deletes share the Valkey `message-send` bucket across organizations. Allow 10 per second and 300 per minute per user. During a Valkey outage each instance applies its own full limits. Alert on `lalo.ratelimit.fallback` and account for the replica count. | All environments |
| Routing and logs | Allow PUT and PATCH with JSON and DELETE without a request body under `/v1/orgs/{orgId}/conversations/…`. Exclude request bodies and query strings from gateway logs. Edited text is private. | All environments |
| Deleted text | Deletion clears the live body. Earlier versions can remain until vacuum, publication completion or WAL and backup expiry. Keep 30 days of point-in-time recovery and 12 monthly copies. Include this retention in the PRD Q7 legal review. | All environments |
