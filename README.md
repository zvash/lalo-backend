# Lalo

## Check the backend

Use JDK 25 and the Maven wrapper. Run `make help` for the local commands.

- `make test` runs unit and architecture tests without Docker. It checks every public operation in
  `api/openapi.json` against the isolation catalog.
- `make isolation` runs the tagged catalog, tenant and conversation checks with Docker. Add a case
  in `TenantIsolationCatalog` with each new operation. Add a second case in
  `ConversationIsolationCatalog` for conversation paths and filters.
- `make verify` runs the full build, including isolation, both smoke token modes in Testcontainers,
  and OpenAPI compatibility checks. It does not need a running local backend.

## Check a running local stack

Start Docker, run `make up`, then run `make run`. In another terminal, run one of these commands.

```sh
make smoke
make smoke SMOKE_TOKENS=pkce:lalo-web:http://127.0.0.1:3000/callback
```

Each run registers and verifies two new users, creates an organization, checks an invitation through
active membership and verifies that a password reset link works once. Member search follows in
milestone 17. No seed data or admin credentials are needed. The accounts, mail and organization
remain in the local stack. `make down` preserves data. **`make reset` deletes local Compose volumes.**

The runner defaults to the API on localhost port 8080, the Lalo realm on 8180 and Mailpit on 8025.
For other local ports set `SMOKE_API`, `SMOKE_ISSUER` (including `/realms/lalo`) and `SMOKE_MAILBOX`
(with the `mailpit:` prefix). Use loopback addresses and a reserved `.test` mail domain.
Staging requires a separately reviewed allowlist. Production is excluded.
