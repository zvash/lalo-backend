#!/bin/sh
# Local development only. Creates the bucket and the Backend's own access key. Safe to run again.
set -eu
export RC_CONFIG_DIR=/tmp/rc

tries=0
until curl -sf http://localhost:9000/health/ready >/dev/null; do
  tries=$((tries + 1))
  [ "$tries" -lt 60 ] || { echo "rustfs-init: RustFS is not ready." >&2; exit 1; }
  sleep 1
done

rc alias set local http://localhost:9000 "$RUSTFS_ACCESS_KEY" "$RUSTFS_SECRET_KEY"
rc bucket create local/lalo-files --ignore-existing
rc admin policy create local/ lalo-files-rw /init/lalo-files-policy.json
rc admin user add local/ lalo-backend local-rustfs-backend
rc admin policy attach local/ lalo-files-rw --user lalo-backend

touch /tmp/rustfs-init-done
