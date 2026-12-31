#!/usr/bin/env bash
# Exercise paging and roster guards without signing in or sending mail.
set -euo pipefail
seed_dir=$(dirname "$0")
source <(sed -n '/^fail()/p; /^pages()/,/^}/p; /^ensure_group()/,/^}/p' "$seed_dir/seed.sh")
org=test
workspace=test
token() { printf '%s' "${1%@*}"; }
api_request() {
  case "$2" in
    me) jq -cn --arg id "$1" '{userId:$id}' ;;
    'workspaces/test/conversations?kind=GROUP&limit=100')
      echo '{"items":[{"name":"Release team","creatorId":"sara","id":"one"}],"nextCursor":"more"}' ;;
    'workspaces/test/conversations?kind=GROUP&limit=100&cursor=more')
      jq -cn --arg creator "$other" '{items:[{name:"Release team",creatorId:$creator,id:"two"}]}' ;;
    'workspaces/test/conversations/one/members?limit=100')
      echo '{"items":[{"userId":"sara","role":"CREATOR","status":"ACTIVE"},{"userId":"mehmet","role":"MEMBER","status":"ACTIVE"}],"nextCursor":"last"}' ;;
    'workspaces/test/conversations/one/members?limit=100&cursor=last')
      jq -cn --arg user "$last" '{items:[{userId:$user,role:"MEMBER",status:"ACTIVE"}]}' ;;
    *) fail "Unexpected group request." ;;
  esac
}
seed_message_id() { [[ $1 == release && $2 == 79 ]] && echo final; }
seed_finished() { [[ $3 == sara && $4 == final ]] && echo true; }
other=sara
last=ines
if output=$(ensure_group 2>&1); then exit 1; fi
[[ $output == "Several groups are named Release team." ]]
other=ines
last=ahmed
[[ $(ensure_group 2>&1) == *"Skipping group messages." ]]
last=ines
[[ $(ensure_group) == "Release team: nothing to do" ]]
