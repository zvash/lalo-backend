#!/usr/bin/env bash
# TRD 14.8 steps 1–5. Only the local development realm accepts this grant.
set -euo pipefail
API=${API:-http://localhost:8080}
KEYCLOAK=${KEYCLOAK:-http://localhost:8180}
MAILPIT=${MAILPIT:-http://localhost:8025}
MANAGEMENT=${MANAGEMENT:-${API%:*}:8081}
SEARCH=${SEARCH:-http://localhost:9200}
case ${SIZE:-} in
  ""|large) ;;
  *) echo "Use SIZE=large or leave SIZE empty." >&2; exit 2 ;;
esac
export API KEYCLOAK MAILPIT MANAGEMENT SEARCH
for url in "$API" "$KEYCLOAK" "$MAILPIT" "$MANAGEMENT" "$SEARCH"; do
  [[ "$url" =~ ^http://(localhost|127\.0\.0\.1):[1-9][0-9]{0,4}$ ]] ||
    { echo "seed.sh works only with the local stack." >&2; exit 2; }
done

fail() { echo "$1" >&2; exit 1; }
if [[ ${SIZE:-} == large ]]; then
  # The regular seed reports sample names. Keep the large run to counts only.
  SIZE="" bash "${BASH_SOURCE[0]}" >/dev/null 2>&1 || fail "Sample setup failed. Check the local stack."
  seed_dir=$(dirname "${BASH_SOURCE[0]}")
  exec python3 -B "$seed_dir/large.py"
fi

local_curl() { curl -q --noproxy '*' -s --max-time 15 "$@"; }
local_curl -f "$MANAGEMENT/actuator/health" >/dev/null || fail "Start the backend first with make run."
# Compose may report a running container while Keycloak is still importing the realm.
wait_for_realm() {
  local deadline=$((SECONDS + 60))
  until local_curl -f --max-time 2 "$KEYCLOAK/realms/comms/.well-known/openid-configuration" |
    jq -e '.token_endpoint | type == "string"' >/dev/null 2>&1; do
    (( SECONDS < deadline )) || fail "Timed out waiting for the local Keycloak realm."
    sleep 1
  done
}
wait_for_realm

token() {
  local_curl -f "$KEYCLOAK/realms/comms/protocol/openid-connect/token" -d grant_type=password \
    -d client_id=comms-dev-cli --data-urlencode "username=$1" -d password=Local-dev-pass-1 |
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
    if [[ ${include_status:-false} == true ]]; then printf '%s\n' "$code"; fi
    printf '%s\n' "${result#*$'\r\n\r\n'}"
    return
  fi
  if [[ $code == 429 ]]; then
    delay=$(awk 'tolower($1)=="retry-after:" {print int($2)}' <<<"$result")
    if [[ ${wait_when_limited:-false} == true ]]; then
      if (( delay < 1 )); then delay=1; fi
      sleep "$delay" || exit 1
      return 75
    fi
    fail "Too many requests. Wait $delay seconds before running make seed again."
  fi
  error=$(jq -r '.code // empty' <<<"${result#*$'\r\n\r\n'}" 2>/dev/null || true)
  [[ $error != USERNAME_TAKEN ]] || fail "Another account uses a sample username."
  [[ $error != INVITATION_SEND_LIMIT ]] || fail "The invitation reached its send limit. Revoke it before inviting again."
  fail "The local API returned HTTP $code. Check the sample accounts and their permissions."
}

pages() {
  local auth=$1 route=$2 cursor='' page separator='?'
  [[ $route != *\?* ]] || separator='&'
  while :; do
    page=$(api_request "$auth" "${route}${separator}limit=100${cursor:+&cursor=$cursor}") || return 1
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
  accepted=$(api_request "$guest" "invitations/$link/accept" -X POST -H 'Content-Type: application/json' -d "$(jq -cn --arg username "${email%@*}" '{username:$username}')")
  [[ $(jq -r .id <<<"$accepted") == "$org" ]] || fail "Unexpected organization."
  echo "$name: invited <$email>"
  changed=true
}

seed_message_id() {
  local digest
  # Reserve the UUID version and variant digits. The other digits come from SHA-256.
  digest=$(printf 'comms-seed:%s:%s:%s' "$org" "$1" "$2" | "${sha256[@]}") || return 1
  printf '%s-%s-8%s-8%s-%s\n' "${digest:0:8}" "${digest:8:4}" "${digest:13:3}" "${digest:17:3}" "${digest:20:12}"
}

seed_finished() {
  local auth=$1 route=$2 sender=$3 last_id=$4 page before='' limit=1
  while :; do
    page=$(api_request "$auth" "$route?limit=$limit${before:+&beforeSeq=$before}") || return 1
    if jq -e --arg sender "$sender" --arg id "$last_id" \
      'any(.items[]; .senderId == $sender and .clientMessageId == $id)' <<<"$page" >/dev/null; then
      printf 'true\n'
      return
    fi
    [[ $(jq -r '.hasMore' <<<"$page") == true ]] || break
    before=$(jq -er '.items[-1].seq | numbers' <<<"$page") || return 1
    limit=100
  done
  printf 'false\n'
}

# CHT-13 allows 10 sends per second per user. The fixed clientMessageId makes a repeat safe (CHT-07).
send_seed_message() {
  local attempt
  for attempt in 1 2 3 4 5; do
    wait_when_limited=true api_request "$@" >/dev/null && return
    [[ $? == 75 ]] || exit 1
  done
  api_request "$@" >/dev/null   # sixth and final attempt, ordinary 429 failure
}

ensure_dm() {
  local first=$1 second=$2 set=$3 first_token second_token first_id second_id
  local response status conversation route complete last_id auth client_id payload line=0 message
  first_token=$(token "$first")
  second_token=$(token "$second")
  first_id=$(api_request "$first_token" me | jq -er .userId)
  second_id=$(api_request "$second_token" me | jq -er .userId)
  response=$(include_status=true api_request "$first_token" "workspaces/$workspace/conversations/direct" \
    -H 'Content-Type: application/json' -d "$(jq -cn --arg userId "$second_id" '{userId:$userId}')")
  status=${response%%$'\n'*}
  conversation=$(jq -er .id <<<"${response#*$'\n'}")
  if [[ $status == 201 ]]; then echo "$name ($set DM): created"; fi

  route="workspaces/$workspace/conversations/$conversation/messages"
  last_id=$(seed_message_id "$set" 40)
  complete=$(seed_finished "$first_token" "$route" "$second_id" "$last_id")
  if [[ $complete == true ]]; then
    echo "$name ($set DM): nothing to do"
    return
  fi

  while IFS= read -r message; do
    line=$((line + 1))
    auth=$first_token
    if (( line % 2 == 0 )); then auth=$second_token; fi
    client_id=$(seed_message_id "$set" "$line")
    payload=$(jq -cn --arg id "$client_id" --arg text "$message" '{clientMessageId:$id,text:$text}')
    send_seed_message "$auth" "$route" -H 'Content-Type: application/json' -d "$payload"
  done <"$seed_dir/$set.txt"
  echo "$name ($set DM): messages ready"
}

# The name is not unique. Check all pages before creating or posting to a group.
ensure_group() {
  local sara mehmet ines sara_id mehmet_id ines_id groups count group roster route complete payload
  local message auth client_id line=0
  sara=$(token sara@acme.test)
  mehmet=$(token mehmet@acme.test)
  ines=$(token ines@acme.test)
  sara_id=$(api_request "$sara" me | jq -er .userId)
  mehmet_id=$(api_request "$mehmet" me | jq -er .userId)
  ines_id=$(api_request "$ines" me | jq -er .userId)
  route="workspaces/$workspace/conversations"
  groups=$(pages "$sara" "$route?kind=GROUP" |
    jq -sc --arg id "$sara_id" '[.[] | select(.creatorId==$id and .name=="Release team")]')
  count=$(jq length <<<"$groups")
  if (( count > 1 )); then
    fail "Several groups are named Release team."
  elif (( count == 0 )); then
    payload=$(jq -cn --arg m "$mehmet_id" --arg i "$ines_id" '{name:"Release team",memberIds:[$m,$i]}')
    group=$(api_request "$sara" "$route/groups" -H "Idempotency-Key: $(uuid)" \
      -H 'Content-Type: application/json' -d "$payload" | jq -er .id)
  else
    group=$(jq -er '.[0].id' <<<"$groups")
  fi
  roster=$(pages "$sara" "$route/$group/members")
  if ! jq -se --arg s "$sara_id" --arg m "$mehmet_id" --arg i "$ines_id" \
      'all(.[]; .status=="ACTIVE") and (map(.userId)|sort)==([$s,$m,$i]|sort)
       and any(.[]; .userId==$s and .role=="CREATOR")' <<<"$roster" >/dev/null; then
    echo "Release team: the members changed. Skipping group messages." >&2
    return
  fi
  route="$route/$group/messages"
  complete=$(seed_finished "$sara" "$route" "$sara_id" "$(seed_message_id release 79)")
  if [[ $complete == true ]]; then
    echo "Release team: nothing to do"
    return
  fi
  while IFS= read -r message; do
    line=$((line + 1))
    case $((line % 3)) in
      1) auth=$sara ;;
      2) auth=$mehmet ;;
      0) auth=$ines ;;
    esac
    client_id=$(seed_message_id release "$line")
    payload=$(jq -cn --arg id "$client_id" --arg text "$message" '{clientMessageId:$id,text:$text}')
    send_seed_message "$auth" "$route" -H 'Content-Type: application/json' -d "$payload"
  done <"$seed_dir/release.txt"
  echo "Release team: messages ready"
}

ensure_names() {
  local email=$1 username=$2 nickname=$3 auth current body
  auth=$(token "$email")
  current=$(api_request "$auth" "orgs/$org")
  body=$(jq -cn --arg username "$username" --arg nickname "$nickname" '{username:$username,nickname:$nickname}')
  if jq -e --argjson wanted "$body" '{username, nickname:(.nickname // "")} == $wanted' <<<"$current" >/dev/null; then
    echo "$username: nothing to do"
    return
  fi
  api_request "$auth" "workspaces/$workspace/members/me" -X PATCH -H 'Content-Type: application/json' -d "$body" >/dev/null
  echo "$username: updated membership names"
  changed=true
}

ensure_org() {
  local account=$1 slug=$2 name=$3 owner org workspace existing changed=false members invitations person
  owner=$(token "$account")
  existing=$(pages "$owner" orgs | jq -c --arg slug "$slug" 'select(.slug==$slug)')
  if [[ -z $existing ]]; then
    existing=$(api_request "$owner" orgs -H "Idempotency-Key: $(uuid)" -H 'Content-Type: application/json' \
      -d "$(jq -cn --arg name "$name" --arg slug "$slug" --arg username "${account%@*}" '{name:$name,slug:$slug,username:$username}')")
    echo "$name: created"
    changed=true
  fi
  [[ $(jq -r .role <<<"$existing") == OWNER ]] || fail "$name has a different owner. No roles were changed."
  org=$(jq -er .id <<<"$existing")
  workspace=$(api_request "$owner" me/workspaces | jq -er --arg org "$org" --arg slug "$slug" '.[] | select(.orgId==$org and .slug==$slug) | .workspaceId')
  name=$(jq -er .name <<<"$existing")
  if [[ $slug == acme-design ]]; then
    members=$(pages "$owner" "workspaces/$workspace/members")
    invitations=$(pages "$owner" "orgs/$org/invitations")
    ensure_member ahmed@acme.test ADMIN
    for person in sara mehmet ines; do ensure_member "$person@acme.test" MEMBER; done
    ensure_names "$account" olivia Olivia
    ensure_names ahmed@acme.test ahmed احمد
    ensure_names sara@acme.test sara Sara
    for person in mehmet ines; do ensure_names "$person@acme.test" "$person" ""; done
  else
    ensure_names "$account" gus Gus
  fi
  if [[ $changed == false ]]; then echo "$name: nothing to do"; fi
  if [[ $slug == acme-design ]]; then
    ensure_dm mehmet@acme.test ines@acme.test welcome
    ensure_dm olivia@acme.test ahmed@acme.test planning
    ensure_dm sara@acme.test ines@acme.test review
    ensure_group
  fi
}

seed_dir=$(dirname "${BASH_SOURCE[0]}")
if command -v shasum >/dev/null; then
  sha256=(shasum -a 256)
elif command -v sha256sum >/dev/null; then
  sha256=(sha256sum)
else
  fail "Install shasum or sha256sum to seed direct messages."
fi

ensure_org olivia@acme.test acme-design "Acme Design"
ensure_org gus@globex.test globex "Globex"
