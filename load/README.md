# Realtime DM load

Use one generator with Python 3.10+ and native k6 (tested with 2.0.0). Linux can fall back to
grafana/k6:2.0.0 with host networking. Keep the API on loopback. Run from the repository root.

1. Start a disposable local stack. Set LALO_LOAD_TIMINGS=true before make run to measure listener
   wait and stored message time to publish. The meters also include setup and seed work.
2. Run make seed, then make load PROFILE=local. To change loopback ports set LOAD_API and
   LOAD_ISSUER (including /realms/lalo). The script uses the five Acme logins, opens three DMs
   outside the seed pairs and adds 180 messages. Wait for the ticket quota between repeated runs.
3. Inspect the aggregate summary and actuator metrics. The profile holds 20 sockets for 60 seconds
   at 3 messages per second after a 10 second ramp and a short readiness allowance. Each send
   must reach eight sockets. More than 99% of 1,440 copies must arrive, delivery p95 below 500 ms,
   connection p95 below 1 second and HTTP failures below 1%. A missing socket, wrong recipient,
   throttling, missing samples or dropped iteration fails the check. Receipts use a run UUID,
   send index and per-socket set. Client timing includes the send request and server work.

## Staging in P6

Run `load/run.sh inspect staging` offline without credentials. Never run against production.
P6 uses one isolated generator, 2,500 accounts with two devices each, 1,250 pairs, a 300 second
ramp and 600 seconds at 50 sends per second. Require more than 99.9% of 120,000 expected copies,
HTTP and connection failure rates below 0.1%, and the same latency limits. Reserve enough memory
and file descriptors. Review membership batches, database waits and listener delays again with
Search and Notifications enabled. Compare database and generator clocks using NTP.

For an actual P6 run the platform owner must provision /etc/lalo/load-staging.json, owned by root
and writable only by root. Its JSON object has exactly target (staging), api (HTTPS origin),
issuer (HTTPS origin plus /realms/lalo) and org (canonical UUID). Set LOAD_TARGET, LOAD_API,
LOAD_ISSUER and LOAD_ORG to this approved tuple. Set LOAD_TOKENS_FILE to a mode 0600 file
outside the repository owned by the generator user. Supply a JSON array of 2,500 distinct
grants in pair order, each with access_token, refresh_token and numeric expires_at (Unix seconds).
Use a fresh file for every run. Only the local broker rotates tokens for the lalo-load client.
It serializes refresh per account, retires ambiguous grants and exposes only access tokens to
workers over authenticated loopback. Discard the file after the run. Use a dedicated machine.
Run make load PROFILE=staging only in P6. The runner disables redirects, discards diagnostic
output and excludes URLs from metric tags. Never enable HTTP debug output or save raw tickets.
