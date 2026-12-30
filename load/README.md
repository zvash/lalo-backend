# Realtime DM and group load

Use one generator with Python 3.10+ and native k6 (tested with 2.0.0). Linux can fall back to
grafana/k6:2.0.0 with host networking. Keep the API on loopback. Run from the repository root.

1. Start a disposable local stack. Set COMMS_LOAD_TIMINGS=true before make run to measure listener
   wait and stored message time to publish. The meters also include setup and seed work.
2. Run make seed, then make load PROFILE=local. To change loopback ports set LOAD_API and
   LOAD_ISSUER (including /realms/comms). The script uses the five Acme logins, opens three DMs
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

For an actual P6 run the platform owner must provision /etc/comms/load-staging.json, owned by root
and writable only by root. Its JSON object has exactly target (staging), api (HTTPS origin),
issuer (HTTPS origin plus /realms/comms) and org (canonical UUID). Set LOAD_TARGET, LOAD_API,
LOAD_ISSUER and LOAD_ORG to this approved tuple. Set LOAD_TOKENS_FILE to a mode 0600 file
outside the repository owned by the generator user. Supply a JSON array of 2,500 distinct
grants in pair order, each with access_token, refresh_token and numeric expires_at (Unix seconds).
Use a fresh file for every run. Only the local broker rotates tokens for the comms-load client.
It serializes refresh per account, retires ambiguous grants and exposes only access tokens to
workers over authenticated loopback. Discard the file after the run. Use a dedicated machine.
Run make load PROFILE=staging only in P6. The runner disables redirects, discards diagnostic
output and excludes URLs from metric tags. Never enable HTTP debug output or save raw tickets.

## Group profiles

After seeding, run `make load PROFILE=local SCRIPT=group`. The default script remains `dm`.
Sara creates one group with the other four Acme accounts. Each person opens four sockets.
The five senders rotate through 180 messages over 60 seconds. Sara renames the group every
10 seconds. Each socket counts the USER message once per run and send index. It counts the
rename system message and the conversation update separately. Teardown makes everyone leave,
creator last. Each run adds one closed group and about 180 user messages to the database.
Use a disposable stack. The limits are 20 creations per creator per hour and 10 tickets per
account per minute. Allow the ticket bucket to refill before repeating a profile.

Local requires more than 99% of 3,600 message copies, all 120 copies of each rename frame
type and HTTP failures below 1%. Both profiles require delivery and rename frame p95 below
500 ms, rename HTTP p95 below 300 ms, connect p95 below 1 second, all sockets held, and
zero wrong recipients, throttles or dropped iterations. Compare the change in total time
and count for `comms.load.listener.wait` before and after the run to get mean queue delay.

Use `load/run.sh inspect staging group` for offline validation. Reserve
`make load PROFILE=staging SCRIPT=group` for P6 with the protected broker settings above.
Use the first 2,200 accounts in consecutive groups of 10, 20, through 100 people, repeated
four times. The last account in each group is its creator. Ramp 4,400 sockets over 300 seconds,
hold for 600 seconds with 10 sends per second and rename one group every five seconds.
Require more than 99.9% of 660,000 USER copies and HTTP failures below 0.1%.

## Search profiles

Run `make seed SIZE=large` on a disposable local stack, then
`make load PROFILE=local SCRIPT=search`. The first 50 load accounts share 5 searches
per second for 60 seconds after a 10-second ramp. Each route must stay below 500 ms at
p95. Fewer than 1% of HTTP requests may fail. Fewer than 1% of common-word queries
may be empty. No profile allows 429 responses or dropped iterations.

Inspect with `load/run.sh inspect staging search`. Only P6 runs
`make load PROFILE=staging SCRIPT=search`. Use the staging controls above with
500 distinct protected grants and LOAD_ORG for a dataset of the same shape. Each
account needs conversations and indexed messages. The 120-second ramp leads to
50 searches per second for 600 seconds with fewer than 0.1% HTTP failures.
Keep query strings and request bodies out of all logs and traces.
