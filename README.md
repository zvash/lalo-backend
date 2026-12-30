# Backend

## Check the backend

Use JDK 25 and the Maven wrapper. Run `make help` for the local commands.
After switching from a branch with the old Java packages, run `./mvnw clean` once.
Otherwise JUnit can still find old test classes in `target/`.

- `make test` runs unit and architecture tests without Docker. It checks every public operation in
  `api/openapi.json` against the isolation catalog.
- `make isolation` runs the tagged catalog, tenant, conversation and WebSocket checks with Docker. Add a case
  in `TenantIsolationCatalog` with each new operation. Add a second case in
  `ConversationIsolationCatalog` for conversation paths and filters.
- `make verify` runs the full build, including isolation, both smoke token modes in Testcontainers,
  and OpenAPI compatibility checks. It does not need a running local backend.

## Check a running local stack

The Compose project `comms` uses its own volumes. Stop any previous stack on the same ports
before starting this one. Run `make seed` with the backend running if you want sample data.

Copy `.env.example` to `.env` and set `PRODUCT_NAME` on one line without quotes.
Keep this local file out of Git. The name must have 1 to 40 characters and no control characters.
Keycloak reads it when it imports the realms. After changing it, run
`docker compose rm -sf keycloak && make up` and restart the backend.
This removes local Keycloak accounts and imports the test accounts again.

Start Docker, run `make up`, then run `make run`. In another terminal, run one of these commands.

```sh
make smoke
make smoke SMOKE_TOKENS=pkce:comms-web:http://127.0.0.1:3000/callback
```

Each run registers and verifies two new users, creates an organization, checks an invitation through
active membership, checks DM delivery on both devices, verifies private read updates and checks that a password reset link works once. Member search follows in
milestone 17. No seed data or admin credentials are needed. The accounts, mail and organization
remain in the local stack. `make down` preserves data. **`make reset` deletes local Compose volumes.**

The runner defaults to the API on localhost port 8080, the realm on 8180 and Mailpit on 8025.
For other local ports set `SMOKE_API`, `SMOKE_ISSUER` (including `/realms/comms`) and `SMOKE_MAILBOX`
(with the `mailpit:` prefix). Use loopback addresses and a reserved `.test` mail domain.
Staging requires a separately reviewed allowlist. Production is excluded.

## Watch a direct message

Run make seed on the local stack. In one terminal run **make watch USER=ines** with websocat
installed. Wait for session.ready. In another terminal or your HTTP client send a message as
Mehmet using [the direct message requests](dev/http/direct-messages.http). Match the ID and
sequence in message.created with the send response. Use a fresh ticket after every disconnect.
Keep ticket URLs and message output private.

See the [Realtime protocol](api/realtime/asyncapi.yaml), [WebSocket requests](dev/http/realtime.http)
and [REST contract](api/openapi.json). The socket receives events. Use REST to send messages,
mark them read and refill gaps.

Run **make load PROFILE=local** after seeding to check 20 sockets for one minute. Each run
adds 180 messages. See [load profiles and prerequisites](load/README.md) for thresholds and
offline staging inspection. The staging run belongs to P6.
