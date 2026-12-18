#!/usr/bin/env bash
# Check this invocation only. A developer may already have reports from make verify.
set -euo pipefail

stamp=$1
unit=target/surefire-reports
integration=target/failsafe-reports

check_report() {
  local report=$1 class=$2
  if [[ ! $report -nt $stamp ]] || ! grep -Fq "classname=\"$class\"" "$report"; then
    echo "Missing isolation results for $class" >&2
    exit 1
  fi
  if grep -q '<skipped' "$report"; then
    echo "Skipped isolation checks in $class" >&2
    exit 1
  fi
}

for class in fixture.isolation.IsolationCatalogTests com.lalo.TenantIsolationCatalogTests; do
  check_report "$unit/TEST-$class.xml" "$class"
done
for class in com.lalo.TenantIsolationNegativeIT com.lalo.ConversationIsolationEngineIT com.lalo.RealtimeIsolationIT com.lalo.chat.GroupRealtimeIsolationIT; do
  check_report "$integration/TEST-$class.xml" "$class"
done
for suite in TenantIsolation ConversationIsolation; do
  check_report "$integration/TEST-com.lalo.IsolationSuitesIT.xml" "com.lalo.IsolationSuitesIT\$$suite"
done
