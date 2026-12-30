#!/usr/bin/env bash
set -euo pipefail
fail() { echo "$1" >&2; exit 1; }
command -v websocat >/dev/null || fail "Install websocat first."
api=${API:-http://localhost:8080}
issuer=${KEYCLOAK:-http://localhost:8180}
for url in "$api" "$issuer"; do
  [[ $url =~ ^http://(localhost|127\.0\.0\.1):[1-9][0-9]{0,4}$ ]] || fail "Use the local stack."
done
name=$USER
[[ $name == *@* ]] || name="$name@acme.test"
local_request() { curl -q --noproxy '*' -sf --max-time 10 "$@"; }
token=$(local_request "$issuer/realms/comms/protocol/openid-connect/token" -d grant_type=password \
  -d client_id=comms-dev-cli --data-urlencode "username=$name" -d password=Local-dev-pass-1 |
  jq -er '.access_token | select(type=="string" and length>0)' 2>/dev/null) || fail "Sign-in failed."
ticket=$(local_request -X POST -H "Authorization: Bearer $token" "$api/v1/realtime/tickets" |
  jq -er '.ticket | select(test("^[A-Za-z0-9_-]{43}$"))' 2>/dev/null) || fail "Ticket request failed."
websocat -E "${api/http/ws}/v1/realtime?ticket=$ticket" 2>/dev/null || fail "Connection failed."
