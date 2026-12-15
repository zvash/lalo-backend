#!/usr/bin/env bash
# Exercise the real retry loop without a local server or a real delay.
set -eu
source <(sed -n '/^fail()/p; /^api_request()/,/^}/p; /^send_seed_message()/,/^}/p' "$(dirname "$0")/seed.sh")
API=http://localhost
calls=$(mktemp)
trap 'rm -f "$calls"' EXIT
sleep() { [[ $1 == 2 ]]; }
local_curl() {
  { printf "%q " "$@"; echo; } >>"$calls"
  if (( $(wc -l <"$calls") > failures )); then
    printf '\r\n\r\n{}\n201'
  else
    printf 'Retry-After: 2\r\n\r\n{}\n429'
  fi
}
for failures in 5 6; do
  : >"$calls"
  if (send_seed_message token route -d payload); then
    [[ $failures == 5 ]]
  else
    [[ $failures == 6 ]]
  fi
  [[ $(wc -l <"$calls") -eq 6 && $(sort -u "$calls" | wc -l) -eq 1 ]]
done
