#!/usr/bin/env bash
# TRD 14.8 steps 1 and 2. Only the local development realm accepts this grant.
set -euo pipefail
API=${API:-http://localhost:8080}
KEYCLOAK=${KEYCLOAK:-http://localhost:8180}
MAILPIT=${MAILPIT:-http://localhost:8025}
MANAGEMENT=${MANAGEMENT:-${API%:*}:8081}
for url in "$API" "$KEYCLOAK" "$MAILPIT" "$MANAGEMENT"; do
  [[ "$url" =~ ^http://(localhost|127\.0\.0\.1):[1-9][0-9]{0,4}$ ]] ||
    { echo "seed.sh works only with the local stack." >&2; exit 2; }
done

fail() { echo "$1" >&2; exit 1; }
local_curl() { curl -q --noproxy '*' -s --max-time 15 "$@"; }
local_curl -f "$MANAGEMENT/actuator/health" >/dev/null || fail "Start the backend first with make run."
# Compose may report a running container while Keycloak is still importing the realm.
wait_for_realm() {
  local deadline=$((SECONDS + 60))
  until local_curl -f --max-time 2 "$KEYCLOAK/realms/lalo/.well-known/openid-configuration" |
    jq -e '.token_endpoint | type == "string"' >/dev/null 2>&1; do
    (( SECONDS < deadline )) || fail "Timed out waiting for the local Keycloak realm."
    sleep 1
  done
}
wait_for_realm

token() {
  local_curl -f "$KEYCLOAK/realms/lalo/protocol/openid-connect/token" -d grant_type=password \
    -d client_id=lalo-dev-cli --data-urlencode "username=$1" -d password=Local-dev-pass-1 |
    jq -er .access_token || fail "Could not sign in to the local realm."
}
uuid() { uuidgen 2>/dev/null || cat /proc/sys/kernel/random/uuid; }

# Keep credentials, response bodies and links out of the terminal.
api_request() {
  local auth=$1 route=$2 result code delay error
  shift 2
  result=$(local_curl -i -w $'\n%{http_code}' -H "Authorization: Bearer $auth" "$API/v1/$route" "$@") ||
    fail "Could not reach the local API."
  code=${result##*$'\n'}
  result=${result%$'\n'*}
  if [[ $code == 2?? ]]; then
    printf '%s\n' "${result#*$'\r\n\r\n'}"
    return
  fi
  if [[ $code == 429 ]]; then
    delay=$(awk 'tolower($1)=="retry-after:" {print int($2)}' <<<"$result")
    fail "Too many requests. Wait $delay seconds before running make seed again."
  fi
  error=$(jq -r '.code // empty' <<<"${result#*$'\r\n\r\n'}" 2>/dev/null || true)
  [[ $error != INVITATION_SEND_LIMIT ]] || fail "The invitation reached its send limit. Revoke it before inviting again."
  fail "The local API returned HTTP $code. Check the sample accounts and their permissions."
}

pages() {
  local auth=$1 route=$2 cursor='' page
  while :; do
    page=$(api_request "$auth" "$route?limit=100${cursor:+&cursor=$cursor}") || return 1
    jq -c '.items[]' <<<"$page" || return 1
    cursor=$(jq -r '.nextCursor // empty' <<<"$page") || return 1
    [[ -n $cursor ]] || break
  done
}

# Search by recipient and compare IDs. Never choose a message by its timestamp.
mail_ids() {
  local_curl -f "$MAILPIT/api/v1/search" -G --data-urlencode "query=to:$1" |
    jq -c '[.messages[].ID]' || fail "Cannot read the local mailbox."
}
new_link() {
  local email=$1 before=$2 id secret info attempt ids
  for ((attempt=0; attempt<45; attempt++)); do
    ids=$(mail_ids "$email") || return 1
    for id in $(jq -r --argjson before "$before" '. - $before | .[]' <<<"$ids"); do
      [[ $id =~ ^[a-zA-Z0-9_-]+$ ]] || continue
      secret=$(local_curl -f "$MAILPIT/api/v1/message/$id" |
        jq -r '.Text | capture("#(?<token>[A-Za-z0-9_-]{43})(\\s|$)").token') || continue
      [[ -n $secret ]] || continue
      info=$(local_curl -f "$API/v1/invitations/$secret") || continue
      if jq -e --arg name "$name" '.organizationName==$name' <<<"$info" >/dev/null; then
        printf '%s' "$secret"
        return
      fi
    done
    sleep 1
  done
  fail "Timed out waiting for a working invitation for $email."
}

ensure_member() {
  local email=$1 role=$2 current pending before link result accepted
  current=$(jq -r --arg email "$email" 'select(.details.status=="ACTIVE" and (.details.email|ascii_downcase)==$email) | .details.role' <<<"$members")
  if [[ -n $current ]]; then
    [[ $current == "$role" ]] || echo "$name: keeping the existing $current role for $email." >&2
    return
  fi
  pending=$(jq -c --arg email "$email" 'select(.status=="PENDING" and .email==$email)' <<<"$invitations")
  before=$(mail_ids "$email")
  if [[ -n $pending ]]; then
    [[ $(jq -r .role <<<"$pending") == "$role" ]] || fail "The pending invitation for $email has a different role."
    api_request "$owner" "orgs/$org/invitations/$(jq -r .id <<<"$pending")/resend" -X POST -H "Idempotency-Key: $(uuid)" >/dev/null
  else
    result=$(api_request "$owner" "orgs/$org/invitations" -H "Idempotency-Key: $(uuid)" -H 'Content-Type: application/json' \
      -d "$(jq -cn --arg email "$email" --arg role "$role" '{emails:[$email],role:$role}')")
    [[ $(jq -r '.items[0].result' <<<"$result") == INVITED ]] || fail "Membership changed. Run make seed again."
  fi
  link=$(new_link "$email" "$before")
  local guest
  guest=$(token "$email")
  accepted=$(api_request "$guest" "invitations/$link/accept" -X POST)
  [[ $(jq -r .id <<<"$accepted") == "$org" ]] || fail "Unexpected organization."
  echo "$name: invited <$email>"
  changed=true
}

ensure_org() {
  local account=$1 slug=$2 name=$3 owner org existing changed=false members invitations
  owner=$(token "$account")
  existing=$(pages "$owner" orgs | jq -c --arg slug "$slug" 'select(.slug==$slug)')
  if [[ -z $existing ]]; then
    existing=$(api_request "$owner" orgs -H "Idempotency-Key: $(uuid)" -H 'Content-Type: application/json' \
      -d "$(jq -cn --arg name "$name" --arg slug "$slug" '{name:$name,slug:$slug}')")
    echo "$name: created"
    changed=true
  fi
  [[ $(jq -r .role <<<"$existing") == OWNER ]] || fail "$name has a different owner. No roles were changed."
  org=$(jq -er .id <<<"$existing")
  name=$(jq -er .name <<<"$existing")
  if [[ $slug == acme-design ]]; then
    members=$(pages "$owner" "orgs/$org/members")
    invitations=$(pages "$owner" "orgs/$org/invitations")
    ensure_member ahmed@acme.test ADMIN
    for person in sara mehmet ines; do ensure_member "$person@acme.test" MEMBER; done
  fi
  if [[ $changed == false ]]; then echo "$name: nothing to do"; fi
}

ensure_org olivia@acme.test acme-design "Acme Design"
ensure_org gus@globex.test globex "Globex"
