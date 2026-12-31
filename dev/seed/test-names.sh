#!/usr/bin/env bash
set -euo pipefail
source <(sed -n '/^fail()/p; /^api_request()/,/^}/p; /^ensure_names()/,/^}/p' "$(dirname "$0")/seed.sh")
org=test
workspace=test
API=http://localhost
token() { echo test; }
local_curl() {
  if [[ "$*" != *PATCH* ]]; then
    printf 'HTTP/1.1 200 OK\r\n\r\n%s\n200' "$current_names"
    return
  fi
  if [[ $conflict == true ]]; then
    printf 'HTTP/1.1 409 Conflict\r\n\r\n{"code":"USERNAME_TAKEN"}\n409'
    return
  fi
  jq -e --arg nick "$expected" '.nickname==$nick and .username=="ahmed"' <<<"${!#}" >/dev/null || exit 1
  printf 'HTTP/1.1 200 OK\r\n\r\n{}\n200'
}
conflict=false
current_names='{"username":"ahmed","nickname":null}'
changed=false
expected=wrong
ensure_names test ahmed ""
[[ $changed == false ]]
expected=احمد
ensure_names test ahmed "$expected"
[[ $changed == true ]]
current_names='{"username":"ahmed","nickname":"before"}'
expected=''
ensure_names test ahmed ""
conflict=true
if output=$(ensure_names test ahmed "" 2>&1); then exit 1; fi
[[ $output == *"Another account"* ]]
