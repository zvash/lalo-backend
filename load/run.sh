#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
mode=run
if [[ ${1:-} == inspect ]]; then mode=inspect; shift; fi
export PROFILE=${1:-local}
export SCRIPT=${2:-dm}
[[ $SCRIPT == dm || $SCRIPT == group || $SCRIPT == search ]] || { echo "Invalid script." >&2; exit 2; }
[[ $# -le 2 && ($PROFILE == local || $PROFILE == staging) ]] || { echo "Invalid profile." >&2; exit 2; }
k6=(k6)
if ! command -v k6 >/dev/null; then
  [[ $(uname) == Linux ]] || { echo "Install native k6 first." >&2; exit 2; }
  k6=(docker run --rm --network host -v "$PWD:/load:ro" -w /load
     -e PROFILE -e LOAD_API -e LOAD_ISSUER -e LOAD_ORG -e LOAD_TARGET -e BROKER -e BROKER_KEY grafana/k6:2.0.0)
fi
file="realtime-$SCRIPT.js"
if [[ $SCRIPT == search ]]; then file=search.js; fi
if [[ $mode == inspect ]]; then
  exec "${k6[@]}" inspect -e PROFILE="$PROFILE" "$file"
fi
exec python3 -B runner.py "${k6[@]}"
