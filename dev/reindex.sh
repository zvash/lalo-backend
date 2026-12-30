#!/usr/bin/env bash
# TRD 14.10: rebuild the search indexes through the Operations API as operator@app.test. Searches keep working.
set -euo pipefail
API=${API:-http://localhost:8080}
KEYCLOAK=${KEYCLOAK:-http://localhost:8180}
TIMEOUT=${TIMEOUT:-1800}
fail() { echo "$1" >&2; exit 1; }
for url in "$API" "$KEYCLOAK"; do
  [[ $url =~ ^http://(localhost|127\.0\.0\.1):[1-9][0-9]{0,4}$ ]] || fail "reindex.sh works only with the local stack."
done
local_curl() { curl -q --noproxy '*' -s --max-time 90 "$@"; }

# Operator tokens live for five minutes, so ask for a new one before every request.
token() {
  local_curl -f "$KEYCLOAK/realms/comms-ops/protocol/openid-connect/token" -d grant_type=password \
    -d client_id=comms-dev-cli --data-urlencode username=operator@app.test -d password=Local-dev-pass-1 |
    jq -er .access_token 2>/dev/null
}
request() {
  local auth
  auth=$(token) || fail "Could not sign in to the local realm comms-ops."
  local_curl -w $'\n%{http_code}' -H "Authorization: Bearer $auth" "$@" "$API/ops/v1/search/indexes$path" ||
    fail "Start the backend first with make run."
}

for index in ${1:-members messages}; do
  path="/$index/rebuild"
  reply=$(request -X POST)
  code=${reply##*$'\n'}
  case $code in
    202) ;;
    401) fail "The backend rejected the operator token. Keycloak may still use the old realm file (AGENTS.md, Search indexing)." ;;
    404) fail "Unknown index: $index. Use members or messages." ;;
    503) fail "OpenSearch does not answer. Check make ps." ;;
    *) fail "The rebuild of $index did not start (HTTP $code)." ;;
  esac
  target=$(jq -er .targetVersion <<<"${reply%$'\n'*}")
  echo "Rebuilding $index as version $target ..."
  path=""
  deadline=$((SECONDS + TIMEOUT))
  while true; do
    reply=$(request)
    row=$(jq -er --arg index "$index" '.items[] | select(.index == $index)' <<<"${reply%$'\n'*}")
    status=$(jq -r .status <<<"$row")
    [[ $status == IDLE && $(jq -r .currentVersion <<<"$row") -ge $target ]] && break
    [[ $status == FAILED ]] && fail "The rebuild of $index failed. See the backend log."
    ((SECONDS < deadline)) || fail "The rebuild of $index still runs. It continues without this command."
    sleep 1
  done
  echo "Search now uses version $target of $index."
done
