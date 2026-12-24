#!/bin/sh
# Local development only. Starts RustFS and runs init.sh beside it. A separate one-off container
# would make "docker compose up --wait" (make up) fail when it exits.
rm -f /tmp/rustfs-init-done          # the healthcheck waits for this file
sh /init/init.sh &
exec /entrypoint.sh rustfs
