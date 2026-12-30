#!/usr/bin/env bash
set -euo pipefail

if [[ -z ${WEB_DIR:-} ]]; then
  shopt -s nullglob
  templates=(../*/config/nginx.conf.template)
  if (( ${#templates[@]} != 1 )); then
    echo "Found ${#templates[@]} web folders. Use make demo WEB_DIR=path/to/web." >&2
    exit 1
  fi
  WEB_DIR=${templates[0]%/config/nginx.conf.template}
fi
if [[ ! -f "$WEB_DIR/config/nginx.conf.template" ]]; then
  echo "WEB_DIR must contain config/nginx.conf.template." >&2
  exit 1
fi
export WEB_DIR
compose=(docker compose --profile demo)
ports=$("${compose[@]}" config --format json | jq -r '.services[].ports[]?.published')
# A second run can reuse ports already published by this project.
owned=$("${compose[@]}" ps --format json | jq -r '.Publishers[]?.PublishedPort')
for port in $ports; do
  if grep -qx "$port" <<<"$owned"; then continue; fi
  if listeners=$(lsof -nP -iTCP:"$port" -sTCP:LISTEN); then
    echo "Port $port is in use. Stop the program below before starting the demo." >&2
    awk 'NR > 1 {print $1, $2}' <<<"$listeners" >&2
    exit 1
  fi
done

BACKEND_REVISION=$(git log -1 --format=%H)
WEB_REVISION=$(git -C "$WEB_DIR" log -1 --format=%H)
export BACKEND_REVISION WEB_REVISION
"${compose[@]}" build backend web opensearch
"${compose[@]}" up -d --wait --no-build
