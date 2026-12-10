#!/usr/bin/env bash
# Builds the backend and deploys it to the plechovruck server (https://plechovruck.at:8443).
# Runs as systemd service "drinkly" on 127.0.0.1:8090, nginx serves it on port 8443 with TLS.
# Settings (public URL, SSO secrets) live on the server in /etc/drinkly/drinkly.env,
# the H2 database in /opt/drinkly/data.
set -euo pipefail
SERVER=root@185.174.253.42
cd "$(dirname "$0")"

./mvnw -q package -DskipTests
rsync -a --delete --chown=root:root --chmod=D755,F644 target/quarkus-app/ "$SERVER":/opt/drinkly/app/
ssh "$SERVER" 'systemctl restart drinkly && systemctl is-active drinkly'
